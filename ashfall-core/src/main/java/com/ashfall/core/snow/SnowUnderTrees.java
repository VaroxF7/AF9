package com.ashfall.core.snow;

import com.ashfall.core.AshfallConfig;
import com.ashfall.core.AshfallCore;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.SnowyBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;

import org.jetbrains.annotations.Nullable;

/**
 * Snow on the ground below trees: vanilla snows onto the leaves only and leaves a bare patch around every trunk. New chunks get it from a feature
 * ({@link SnowUnderTreesFeature}, added to the cold biomes by {@link SnowUnderTreesBiomeModifier}), loaded chunks while it snows ({@link #tickChunk}).
 * Ported from Snow Under Trees by bl4ckscor3 (MIT, licenses/SnowUnderTrees-MIT.txt). The feature keeps the path {@code snow_under_trees}, so it has the
 * same place among a biome's features as the mod's had and every plant of a seed stays where it was.
 */
public final class SnowUnderTrees {

    private static final DeferredRegister<MapCodec<? extends Feature>> FEATURES = DeferredRegister.create(Registries.FEATURE_TYPE, AshfallCore.MOD_ID);
    private static final DeferredRegister<MapCodec<? extends BiomeModifier>> BIOME_MODIFIERS = DeferredRegister.create(
            NeoForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, AshfallCore.MOD_ID);

    static final DeferredHolder<MapCodec<? extends BiomeModifier>, MapCodec<SnowUnderTreesBiomeModifier>> BIOME_MODIFIER = BIOME_MODIFIERS
            .register("snow_under_trees", () -> SnowUnderTreesBiomeModifier.CODEC);

    static {
        FEATURES.register("snow_under_trees", () -> SnowUnderTreesFeature.CODEC);
    }

    /** Dynamic Trees' trunks and leaves are blocks of their own that vanilla's height maps know nothing about. */
    private static final boolean DYNAMIC_TREES = ModList.get().isLoaded("dynamictrees");
    private static final TagKey<Block> BRANCHES = BlockTags.create(Identifier.fromNamespaceAndPath("dynamictrees", "branches"));
    private static final TagKey<Block> LEAVES = BlockTags.create(Identifier.fromNamespaceAndPath("dynamictrees", "leaves"));
    private static final TagKey<Block> FOLIAGE = BlockTags.create(Identifier.fromNamespaceAndPath("dynamictrees", "foliage"));

    private static final RandomSource RANDOM = RandomSource.create();

    private SnowUnderTrees() {}

    public static void register(IEventBus modBus) {
        FEATURES.register(modBus);
        BIOME_MODIFIERS.register(modBus);
    }

    /** Called for every chunk that ticks (SnowUnderTreesTickMixin): while it snows, one column in a sixteenth of the chunks, like vanilla's own snowfall. */
    public static void tickChunk(ServerLevel level, LevelChunk chunk) {
        if (!level.isRaining() || RANDOM.nextInt(16) != 0 || !AshfallConfig.SNOW_WHILE_SNOWING.get()) return;
        ChunkPos chunkPos = chunk.getPos();
        BlockPos column = level.getBlockRandomPos(chunkPos.getMinBlockX(), 0, chunkPos.getMinBlockZ(), 15);
        BlockPos pos = groundUnderLeaves(level, column.getX(), column.getZ());
        if (pos != null && !isExcluded(level.getBiome(pos))) placeSnow(level, pos);
    }

    /** Where the snow of this column goes: null when no leaves are above it, or no ground is below them. */
    @Nullable
    static BlockPos groundUnderLeaves(WorldGenLevel level, int x, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
        if (!level.getBlockState(pos).is(BlockTags.LEAVES)) return null;
        pos.setY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
        if (!DYNAMIC_TREES) return pos;
        // down through the branches and leaves of the dynamic tree
        pos.move(Direction.DOWN);
        BlockState state = level.getBlockState(pos);
        while (state.isAir() || state.is(BRANCHES) || state.is(LEAVES)) {
            if (pos.getY() - 1 < level.getMinY()) return null;
            state = level.getBlockState(pos.move(Direction.DOWN));
        }
        boolean plant = state.is(FOLIAGE) || state.is(BlockTags.FLOWERS) || state.is(Blocks.BROWN_MUSHROOM) || state.is(Blocks.RED_MUSHROOM)
                || state.is(Blocks.SWEET_BERRY_BUSH);
        return plant ? pos : pos.move(Direction.UP);
    }

    /** Lays one layer of snow where vanilla would (cold, dark enough, on a full top face) and gives grass below it its snowy side. */
    static void placeSnow(WorldGenLevel level, BlockPos pos) {
        if (!canSnow(level, pos)) return;
        boolean placed = placeVanillaSnow(level, pos);
        if (!placed) return;
        BlockPos below = pos.below();
        BlockState ground = level.getBlockState(below);
        if (ground.hasProperty(SnowyBlock.SNOWY)) level.setBlock(below, ground.setValue(SnowyBlock.SNOWY, true), Block.UPDATE_CLIENTS);
    }

    private static boolean canSnow(WorldGenLevel level, BlockPos pos) {
        Biome biome = level.getBiome(pos).value();
        if (biome.getPrecipitationAt(pos, level.getSeaLevel()) != Biome.Precipitation.SNOW || !level.getBlockState(pos).canBeReplaced() || biome.warmEnoughToRain(pos, level.getSeaLevel())) return false;
        if (level.isOutsideBuildHeight(pos) || level.getBrightness(LightLayer.BLOCK, pos) >= 10) return false;
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    private static boolean placeVanillaSnow(WorldGenLevel level, BlockPos pos) {
        int maxLayers = level instanceof ServerLevel running ? Math.min(running.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT), SnowLayerBlock.MAX_HEIGHT) : 1;
        if (maxLayers <= 0) return false;
        BlockState state = level.getBlockState(pos);
        if (!state.is(Blocks.SNOW)) {
            if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) level.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(pos, Blocks.SNOW.defaultBlockState(), Block.UPDATE_CLIENTS);
            return true;
        }
        int layers = state.getValue(SnowLayerBlock.LAYERS);
        if (layers >= maxLayers) return false;
        BlockState higher = state.setValue(SnowLayerBlock.LAYERS, layers + 1);
        Block.pushEntitiesUp(state, higher, level, pos);
        level.setBlock(pos, higher, Block.UPDATE_CLIENTS);
        return true;
    }

    static boolean isExcluded(Holder<Biome> biome) {
        return biome.unwrapKey().map(key -> AshfallConfig.SNOW_EXCLUDED_BIOMES.get().contains(key.identifier().toString())).orElse(false);
    }
}
