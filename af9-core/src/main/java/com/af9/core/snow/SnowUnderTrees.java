package com.af9.core.snow;

import com.af9.core.AF9Config;
import com.af9.core.AF9Core;

import com.mojang.serialization.Codec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import javax.annotation.Nullable;

/**
 * Snow on the ground below trees: vanilla snows onto the leaves only and leaves a bare patch around every trunk. New chunks get it from a feature
 * ({@link SnowUnderTreesFeature}, added to the cold biomes by {@link SnowUnderTreesBiomeModifier}), loaded chunks while it snows ({@link #tickChunk}).
 * Ported from Snow Under Trees by bl4ckscor3 (MIT, licenses/SnowUnderTrees-MIT.txt). The feature keeps the path {@code snow_under_trees}, so it has the
 * same place among a biome's features as the mod's had and every plant of a seed stays where it was.
 */
@SuppressWarnings("removal") // new ResourceLocation(ns, path) is the only constructor on 1.20.1
public final class SnowUnderTrees {

    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(ForgeRegistries.FEATURES, AF9Core.MOD_ID);
    private static final DeferredRegister<Codec<? extends BiomeModifier>> BIOME_MODIFIERS = DeferredRegister.create(
            ForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, AF9Core.MOD_ID);

    static {
        FEATURES.register("snow_under_trees", () -> new SnowUnderTreesFeature(NoneFeatureConfiguration.CODEC));
    }
    static final RegistryObject<Codec<SnowUnderTreesBiomeModifier>> BIOME_MODIFIER = BIOME_MODIFIERS.register("snow_under_trees",
            () -> SnowUnderTreesBiomeModifier.CODEC);

    /** Dynamic Trees' trunks and leaves are blocks of their own that vanilla's height maps know nothing about. */
    private static final boolean DYNAMIC_TREES = ModList.get().isLoaded("dynamictrees");
    private static final TagKey<Block> BRANCHES = BlockTags.create(new ResourceLocation("dynamictrees", "branches"));
    private static final TagKey<Block> LEAVES = BlockTags.create(new ResourceLocation("dynamictrees", "leaves"));
    private static final TagKey<Block> FOLIAGE = BlockTags.create(new ResourceLocation("dynamictrees", "foliage"));

    /** Snow Real Magic puts its snow into plants, fences and stairs instead of replacing them. */
    private static final boolean SNOW_REAL_MAGIC = ModList.get().isLoaded("snowrealmagic");

    private static final RandomSource RANDOM = RandomSource.create();

    private SnowUnderTrees() {}

    public static void register(IEventBus modBus) {
        FEATURES.register(modBus);
        BIOME_MODIFIERS.register(modBus);
    }

    /** Called for every chunk that ticks (SnowUnderTreesTickMixin): while it snows, one column in a sixteenth of the chunks, like vanilla's own snowfall. */
    public static void tickChunk(ServerLevel level, LevelChunk chunk) {
        if (!level.isRaining() || RANDOM.nextInt(16) != 0 || !AF9Config.SNOW_WHILE_SNOWING.get()) return;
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
            if (pos.getY() - 1 < level.getMinBuildHeight()) return null;
            state = level.getBlockState(pos.move(Direction.DOWN));
        }
        boolean plant = state.is(FOLIAGE) || state.is(BlockTags.FLOWERS) || state.is(Blocks.BROWN_MUSHROOM) || state.is(Blocks.RED_MUSHROOM)
                || state.is(Blocks.SWEET_BERRY_BUSH);
        return plant ? pos : pos.move(Direction.UP);
    }

    /** Lays one layer of snow where vanilla would (cold, dark enough, on a full top face) and gives grass below it its snowy side. */
    static void placeSnow(WorldGenLevel level, BlockPos pos) {
        if (!canSnow(level, pos)) return;
        boolean placed = SNOW_REAL_MAGIC ? SnowRealMagicCompat.placeSnow(level, pos) : placeVanillaSnow(level, pos);
        if (!placed) return;
        BlockPos below = pos.below();
        BlockState ground = level.getBlockState(below);
        if (ground.hasProperty(SnowyDirtBlock.SNOWY)) level.setBlock(below, ground.setValue(SnowyDirtBlock.SNOWY, true), Block.UPDATE_CLIENTS);
    }

    private static boolean canSnow(WorldGenLevel level, BlockPos pos) {
        Biome biome = level.getBiome(pos).value();
        if (biome.getPrecipitationAt(pos) != Biome.Precipitation.SNOW || !level.getBlockState(pos).canBeReplaced() || biome.warmEnoughToRain(pos)) return false;
        if (level.isOutsideBuildHeight(pos) || level.getBrightness(LightLayer.BLOCK, pos) >= 10) return false;
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    private static boolean placeVanillaSnow(WorldGenLevel level, BlockPos pos) {
        int maxLayers = level instanceof Level running ? Math.min(running.getGameRules().getInt(GameRules.RULE_SNOW_ACCUMULATION_HEIGHT), SnowLayerBlock.MAX_HEIGHT) : 1;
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
        return biome.unwrapKey().map(key -> AF9Config.SNOW_EXCLUDED_BIOMES.get().contains(key.location().toString())).orElse(false);
    }
}
