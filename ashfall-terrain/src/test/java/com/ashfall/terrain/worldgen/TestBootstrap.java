package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.GameBlocks;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctions;

/** What the tests need of the game: its registries, and empty chunks. */
final class TestBootstrap {
    private TestBootstrap() {
    }

    /** Where the mod's data and assets lie: the game runs the tests in a folder of its own. */
    static final java.nio.file.Path RESOURCES = java.nio.file.Path.of(System.getProperty("terra.test.resources", "src/main/resources"));

    static void bootStrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** The settings a generator needs in a test: height and sea of the overworld, and a router and surface rule that say nothing. */
    static Holder<NoiseGeneratorSettings> settings() {
        DensityFunction zero = DensityFunctions.zero();
        return Holder.direct(new NoiseGeneratorSettings(NoiseSettings.create(-64, 384), Blocks.WATER.defaultBlockState(), new NoiseRouter(zero, zero, zero, zero, zero, zero, zero, zero),
                Holder.direct(null), List.of(), 63, true, Optional.empty(), false, NoiseGeneratorSettings.DebugFunctions.EMPTY));
    }

    /** Puts a block into a tag, which only data packs do in the game. */
    static void bindTag(Block block, TagKey<Block> tag) {
        try {
            Method bind = Holder.Reference.class.getDeclaredMethod("bindTags", Collection.class);
            bind.setAccessible(true);
            bind.invoke(block.builtInRegistryHolder(), List.of(tag));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static ProtoChunk chunk(ChunkPos pos, int minY, int height, Registry<Biome> biomes) {
        return new ProtoChunk(pos, UpgradeData.EMPTY, LevelHeightAccessor.create(minY, height), PalettedContainerFactory.create(biomes), null);
    }

    /**
     * The rock layers, which a real chunk gets during decoration ({@link TerraRockLayers#populateChunk}) and a column of {@link TerraColumns#buildColumn} at once. In the
     * 1.20.1 tests the blocks of the mod did not exist and both stayed stone; here the mod is loaded.
     */
    static void rockLayers(ProtoChunk chunk, TerraBiomeSource source) {
        rockLayers(chunk, source, (x, z) -> TerraColumns.clampSurface(TerraColumns.rawHeight(source, x, z, 63), chunk.getMinY(), chunk.getMaxY()));
    }

    /** As above, with the surface height of a column given. */
    static void rockLayers(ProtoChunk chunk, TerraBiomeSource source, java.util.function.IntBinaryOperator surface) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 256; i++) {
            int x = chunk.getPos().getMinBlockX() + (i >> 4), z = chunk.getPos().getMinBlockZ() + (i & 15);
            // the same surface as TerraColumns.buildColumn. The decoration step takes the first free block instead, one higher, so a column whose ground
            // is at exactly y 57 gets shore rocks from one and land rocks from the other; it was like that on 1.20.1 and is not what these tests are for
            int top = surface.applyAsInt(x, z);
            TerraRockLayers.applyColumn(new TerraColumns.Column() {
                @Override
                public BlockState get(int y) {
                    return chunk.getBlockState(p.set(x, y, z));
                }

                @Override
                public void set(int y, BlockState state) {
                    chunk.setBlockState(p.set(x, y, z), state, 0);
                }
            }, source, x, z, top);
        }
    }
}
