package com.ashfall.terrain.worldgen;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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
}
