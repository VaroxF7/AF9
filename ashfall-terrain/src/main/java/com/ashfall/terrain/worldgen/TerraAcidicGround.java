package com.ashfall.terrain.worldgen;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.registry.RegistryObject;
import com.ashfall.terrain.TerraBlocks;
import com.ashfall.terrain.TerraRibbenBlocks;
import com.ashfall.terrain.util.NoiseGenerator;
import com.ashfall.terrain.worldgen.TerraColumns.Column;

/**
 * The surface of the Acidic Plain ({@link TerraAcidicPlain}): red turf on its terraces, bare soil and moss in patches, pale rock on the steps, the outcrops and the mountain, pale
 * rubble along the rivers and at the sea; and the rivers themselves, whose water is Ribben Lites down to the bed. Each material lies in patches of its own, none is mixed block by block.
 *
 * <p>Pure functions of the biome source and the position, called from {@link TerraColumns#paintSurface}, so real chunks and SeedGen agree.
 */
final class TerraAcidicGround {

    private TerraAcidicGround() {}

    /** How far down the pale rock reaches under the ground. */
    private static final int ROCK_DEPTH = 14;

    /** A block of the plain, or what stands for it where the blocks are not registered (unit tests). */
    private static BlockState or(RegistryObject<? extends Block> block, Block other) {
        BlockState s = block.isPresent() ? block.get().defaultBlockState() : null;
        return s != null ? s : other.defaultBlockState();
    }

    static BlockState palestone() {
        return or(TerraRibbenBlocks.PALESTONE, Blocks.CALCITE);
    }

    static BlockState liquid() {
        return or(TerraRibbenBlocks.LIQUID_BLOCK, Blocks.STAINED_GLASS.red());
    }

    /**
     * Paints a column of the island or of the shallows round it.
     *
     * @param topY the top block: the ground, or the water over it
     * @return false where the floor is that of the ordinary sea
     */
    static boolean paint(Column col, TerraBiomeSource biomes, NoiseGenerator n, TerraAcidicPlain.Ground g, int wx, int wz, int topY, int seaLevel, int minY) {
        int ground = topY;
        while (ground > minY + 1 && col.get(ground).is(Blocks.WATER)) ground--;
        float fine = n.noise2(wx / 5.5f + 13.0f, wz / 5.5f - 41.0f), patch = n.noise2(wx / 17.0f - 27.0f, wz / 17.0f + 9.0f), broad = n.noise2(wx / 63.0f + 5.0f, wz / 63.0f + 87.0f);
        float inland = g.inland, river = g.river, plain = g.plain;
        boolean liquid = g.liquid, rock = g.rock > 0.0f;
        if (ground < topY) return bed(col, g, ground, seaLevel, minY, fine, patch, inland, river, liquid);
        if (inland <= 0.0f) return false; // an islet of the ordinary sea

        int t = ground - seaLevel;
        int low = Math.min(Math.min(biomes.heightAt(wx - 1, wz, seaLevel), biomes.heightAt(wx + 1, wz, seaLevel)),
                Math.min(biomes.heightAt(wx, wz - 1, seaLevel), biomes.heightAt(wx, wz + 1, seaLevel)));
        int drop = ground - low;
        BlockState pale = palestone(), rubble = or(TerraRibbenBlocks.PALESTONE_RUBBLE, Blocks.GRAVEL), soil = or(TerraRibbenBlocks.SOIL, Blocks.COARSE_DIRT);
        if (rock) {
            int foot = seaLevel + Math.round(plain);
            lay(col, ground, ground - foot + ROCK_DEPTH, minY, pale);
            // moss and turf on some of the lower ledges, none on the peak
            if (drop <= 3 && t < 34 && patch + 0.4f * fine > 0.30f) lay(col, ground, 1, minY, or(patch > 0.5f ? TerraRibbenBlocks.TURF : TerraRibbenBlocks.MOSS, Blocks.GRASS_BLOCK));
            return true;
        }
        lay(col, ground, ROCK_DEPTH, minY, pale);
        if (inland < 4.5f + 3.0f * fine + 3.0f * patch && t <= 2) { // the shore
            lay(col, ground, 3, minY, rubble);
            return true;
        }
        if (river > 0.0f && river < 2.4f + 2.2f * patch + 0.8f * fine && t <= 2) { // a bank: pale and stony, crusted where the liquid dries
            lay(col, ground, 2, minY, patch > 0.42f ? or(TerraRibbenBlocks.CRUST, Blocks.CALCITE) : rubble);
            return true;
        }
        // the steps between the terraces show the rock in long stretches, elsewhere only soil
        if (drop >= 2 && patch + 0.5f * broad > 0.02f || patch > 0.60f && broad > 0.12f) return true;
        lay(col, ground, 3, minY, soil);
        float bare = patch * 0.75f + 0.25f * fine;
        if (bare < -0.50f) return true;
        float damp = 0.55f * broad + 0.45f * n.noise2(wx / 12.0f + 77.0f, wz / 12.0f + 31.0f) + 0.30f * (1.0f - TerraTerrain.smooth(2.0f, 26.0f, river));
        lay(col, ground, 1, minY, or(damp > 0.38f ? TerraRibbenBlocks.MOSS : TerraRibbenBlocks.TURF, Blocks.GRASS_BLOCK));
        return true;
    }

    /** The floor under water: the river's, whose water becomes Ribben Lites, or that of the shallows. */
    private static boolean bed(Column col, TerraAcidicPlain.Ground g, int ground, int seaLevel, int minY, float fine, float patch, float inland, float river, boolean liquid) {
        BlockState pale = palestone(), rubble = or(TerraRibbenBlocks.PALESTONE_RUBBLE, Blocks.GRAVEL);
        if (inland > 0.0f) {
            lay(col, ground, ROCK_DEPTH, minY, pale);
            if (river > -1.8f + fine) lay(col, ground, 2, minY, rubble);
            else lay(col, ground, 2, minY, patch > 0.1f ? or(TerraRibbenBlocks.SOAKED_ROCK, Blocks.DYED_TERRACOTTA.red()) : or(TerraRibbenBlocks.CORRODED_ROCK, Blocks.TUFF));
            if (liquid) {
                BlockState red = liquid();
                for (int y = ground + 1; y <= seaLevel; y++) col.set(y, red);
            }
            return true;
        }
        // the rubble of the shore runs out into the sand and gravel of the sea in tongues, farther where a river carries it
        float reach = 26.0f + 20.0f * patch + 8.0f * fine + 34.0f * (1.0f - TerraTerrain.smooth(-3.0f, 14.0f, river));
        if (-inland > reach || seaLevel - ground > 16) return false;
        lay(col, ground, 7, minY, pale);
        lay(col, ground, 3, minY, rubble);
        return true;
    }

    /** Replaces the plain rock and what was laid on it before, from {@code from} down over {@code count} blocks. */
    private static void lay(Column col, int from, int count, int minY, BlockState s) {
        for (int y = from; y > from - count && y > minY + 5; y--) {
            BlockState now = col.get(y);
            if (!now.isAir() && !now.is(Blocks.WATER) && !now.is(Blocks.BEDROCK)) col.set(y, s);
        }
    }
}
