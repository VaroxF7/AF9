package com.ashfall.terrain.worldgen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.AbstractOreFeature;
import net.minecraft.world.level.levelgen.feature.BlockReplacement;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.GeodeFeature;
import net.minecraft.world.level.levelgen.feature.MonsterRoomFeature;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.CountPlacement;
import net.minecraft.world.level.levelgen.placement.FeaturePlacer;
import net.minecraft.world.level.levelgen.placement.HeightRangePlacement;
import net.minecraft.world.level.levelgen.placement.InSquarePlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.placement.RarityFilter;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockStateMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;

/**
 * How high up a feature can change a block, for the ones that say so themselves: ores, geodes and dungeons are given a range of heights. Far terrain leaves out those that
 * stay under the ground where nobody sees them (tuff blobs, diamonds, most geodes), which took a tenth of the time of a chunk.
 */
final class TerraBuriedFeatures {
    /** how far under the lowest ground a feature must stay: caves and ravines cut into the ground around */
    static final int MARGIN = 12;
    static final int ANYWHERE = Integer.MAX_VALUE;
    /** builds them all the same, to check that nothing visible changes: {@code -Dterra.buried=true} */
    private static final boolean KEEP = Boolean.getBoolean("terra.buried");

    /** placement steps that leave the height alone */
    private static boolean flat(PlacementModifier step) {
        return step instanceof CountPlacement || step instanceof RarityFilter || step instanceof InSquarePlacement || step instanceof BiomeFilter;
    }

    /**
     * Features that place no block at all. Immersive Engineering's notes down where an excavator will find minerals, in a list that belongs to the running game: far terrain
     * must not write to it.
     */
    private static final Set<String> BLOCKLESS = Set.of("blusunrize.immersiveengineering.common.world.FeatureMineralVein");
    private static final int NOWHERE = Integer.MIN_VALUE;

    /** how far around a single blob the ground is looked at: a cliff or the wall of a ravine that close may show it */
    private static final int AROUND = 8;

    private final ChunkGenerator generator;
    private final Map<PlacedFeature, Integer> known = new ConcurrentHashMap<>();
    private final Map<PlacedFeature, Blob> blobs = new ConcurrentHashMap<>();

    /**
     * What a feature takes from the random when it is not built, so that the next one of the same chunk still lands where it does in the real world.
     *
     * @param size  the size of an ore blob, 0 for a feature that is placed once at most: nothing comes after it that could notice
     * @param reach blocks it may change to each side
     * @param above blocks it may change above its place
     */
    private record Blob(int size, int reach, int above) {
        static final Blob NONE = new Blob(-1, 0, 0);
    }

    TerraBuriedFeatures(ChunkGenerator generator) {
        this.generator = generator;
    }

    /** the highest block the feature may change, {@link #ANYWHERE} when that is not known */
    int reach(PlacedFeature feature) {
        if (KEEP) return ANYWHERE;
        Integer reach = this.known.get(feature);
        if (reach == null) this.known.put(feature, reach = this.work(feature));
        return reach;
    }

    /** Places the feature like {@link FeaturePlacer#placeWithBiomeCheck}, without the single blobs that lie deep under the ground around them. */
    void place(PlacedFeature feature, WorldGenLevel level, RandomSource random, BlockPos origin) {
        Blob blob = this.blobs.get(feature);
        if (blob == null) this.blobs.put(feature, blob = blobOf(feature));
        if (blob == Blob.NONE || KEEP) {
            new FeaturePlacer(level, this.generator).placeWithBiomeCheck(feature, random, origin);
            return;
        }
        Blob known = blob;
        PlacementContext context = new PlacementContext(level, this.generator, Optional.of(feature));
        Feature what = feature.feature().value();
        this.walk(feature.placement(), 0, context, random, origin, pos -> {
            if (!buried(level, origin, pos, known)) {
                what.place(level, this.generator, random, pos);
            } else if (known.size > 0) {
                random.nextFloat();
                random.nextInt(3);
                random.nextInt(3);
                for (int i = 0; i < known.size; i++) random.nextDouble();
            }
        });
    }

    /** the places a feature is given, in the order and with the random numbers of {@link FeaturePlacer} */
    private void walk(List<PlacementModifier> steps, int step, PlacementContext context, RandomSource random, BlockPos from, Consumer<BlockPos> place) {
        if (step == steps.size()) {
            place.accept(from);
            return;
        }
        List<BlockPos> next = new ArrayList<>();
        steps.get(step).modify(context, random, from, next::add);
        for (BlockPos pos : next) this.walk(steps, step + 1, context, random, pos, place);
    }

    /** @param origin the corner of the chunk being decorated; the chunks next to it are there as well */
    private static boolean buried(WorldGenLevel level, BlockPos origin, BlockPos pos, Blob blob) {
        int needed = pos.getY() + blob.above + MARGIN;
        int reach = blob.reach + AROUND;
        int fromX = Math.max(origin.getX() - 16, pos.getX() - reach), toX = Math.min(origin.getX() + 31, pos.getX() + reach);
        int fromZ = Math.max(origin.getZ() - 16, pos.getZ() - reach), toZ = Math.min(origin.getZ() + 31, pos.getZ() + reach);
        for (int x = fromX; x <= toX; x++) {
            for (int z = fromZ; z <= toZ; z++) {
                if (level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1 <= needed) return false;
            }
        }
        return true;
    }

    private static Blob blobOf(PlacedFeature feature) {
        boolean once = true;
        for (PlacementModifier step : feature.placement()) {
            if (step instanceof CountPlacement) once = false;
            else if (!(step instanceof HeightRangePlacement) && !flat(step)) return Blob.NONE;
        }
        Feature what = feature.feature().value();
        int above = above(what);
        if (above == ANYWHERE) return Blob.NONE;
        if (what instanceof AbstractOreFeature ore) {
            boolean counted = ore.discardChanceOnAirExposure() <= 0.0f || ore.discardChanceOnAirExposure() >= 1.0f;
            for (BlockReplacement target : ore.targetStates()) {
                counted &= target.target() instanceof TagMatchTest || target.target() instanceof BlockMatchTest || target.target() instanceof BlockStateMatchTest; // these do not draw a number
            }
            return counted || once ? new Blob(counted ? ore.size() : 0, ore.size() / 8 + ore.size() / 16 + 3, above) : Blob.NONE;
        }
        return once && what instanceof GeodeFeature geode ? new Blob(0, geode.maxGenOffset() + 2, above) : Blob.NONE;
    }

    private int work(PlacedFeature feature) {
        if (BLOCKLESS.contains(feature.feature().value().getClass().getName())) return NOWHERE;
        int highest = ANYWHERE;
        for (PlacementModifier step : feature.placement()) {
            if (step instanceof HeightRangePlacement range) highest = this.highest(range);
            else if (!flat(step)) return ANYWHERE;
        }
        if (highest == ANYWHERE) return ANYWHERE;
        int above = above(feature.feature().value());
        return above == ANYWHERE ? ANYWHERE : highest + above;
    }

    /** the most a feature builds above the place it is given, read from the game's code */
    private static int above(Feature feature) {
        if (feature.getClass() == OreFeature.class && feature instanceof OreFeature ore) return ore.size() / 16 + 2;
        if (feature instanceof GeodeFeature geode) return geode.maxGenOffset() + 2;
        if (feature.getClass() == MonsterRoomFeature.class) return 5;
        return ANYWHERE;
    }

    /** the top of a range that is spelled out ({@code uniform} and {@code trapezoid}), read from the form it has in a data pack */
    private int highest(HeightRangePlacement range) {
        JsonElement written = PlacementModifier.CODEC.encodeStart(JsonOps.INSTANCE, range).result().orElse(null);
        if (written == null || !(written.getAsJsonObject().get("height") instanceof JsonObject height) || !(height.get("max_inclusive") instanceof JsonObject top)) return ANYWHERE;
        int bottomOfWorld = this.generator.getMinY();
        int highest = top.has("absolute") ? top.get("absolute").getAsInt()
                : top.has("above_bottom") ? bottomOfWorld + top.get("above_bottom").getAsInt()
                : top.has("below_top") ? bottomOfWorld + this.generator.getGenDepth() - 1 - top.get("below_top").getAsInt() : ANYWHERE;
        if (highest == ANYWHERE || !(height.get("min_inclusive") instanceof JsonObject bottom)) return ANYWHERE;
        // an empty range (the bottom over the top) puts everything at the bottom
        return bottom.has("absolute") && bottom.get("absolute").getAsInt() <= highest || bottom.has("above_bottom") && bottomOfWorld + bottom.get("above_bottom").getAsInt() <= highest ? highest : ANYWHERE;
    }
}
