package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedRandomList;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Animals for archipelago islands and grassy islets. Their biome is chosen by the biome layer (an ocean biome on the small shoals,
 * a land biome by climate on the bigger islands), and an ocean biome has no land animals at all, while the chunk-generation
 * spawn of the vanilla generator reads the biome at one corner of the chunk only. So islands get their own list, picked by the
 * climate at the spot: it is used for the first population when a chunk is generated and for the creature spawner afterwards
 * ({@code NovigenChunkGenerator.getMobsAt}). Mods are used only when installed (Naturalist deer). Server side only.
 */
public final class NovigenIslandWildlife {

    private NovigenIslandWildlife() {}

    private record Entry(EntityType<?> type, int weight, int min, int max) {}

    private static EntityType<?> modded(String id) {
        ResourceLocation rl = new ResourceLocation(id);
        return ForgeRegistries.ENTITY_TYPES.containsKey(rl) ? ForgeRegistries.ENTITY_TYPES.getValue(rl) : null;
    }

    private static void add(List<Entry> list, EntityType<?> type, int weight, int min, int max) {
        if (type != null) list.add(new Entry(type, weight, min, max));
    }

    /** The land animals that fit a climate (temperature -1..1.5ish, rainfall -1..1 as the biome source reports them). */
    private static List<Entry> pool(float temp, float rain) {
        List<Entry> l = new ArrayList<>();
        if (temp < -0.15f) {
            add(l, EntityType.RABBIT, 10, 2, 3);
            add(l, EntityType.FOX, 6, 1, 2);
            add(l, EntityType.SHEEP, 6, 2, 3);
            add(l, EntityType.GOAT, 3, 1, 2);
        } else if (temp > 0.55f) {
            if (rain > 0.1f) {
                add(l, EntityType.PARROT, 6, 1, 2);
                add(l, EntityType.OCELOT, 3, 1, 1);
                add(l, EntityType.CHICKEN, 8, 2, 4);
                add(l, EntityType.PIG, 6, 2, 3);
            } else {
                add(l, EntityType.HORSE, 4, 2, 3);
                add(l, EntityType.RABBIT, 8, 2, 3);
                add(l, EntityType.CHICKEN, 6, 2, 4);
                add(l, EntityType.LLAMA, 2, 2, 3);
            }
        } else {
            add(l, EntityType.SHEEP, 12, 2, 4);
            add(l, EntityType.COW, 8, 2, 4);
            add(l, EntityType.PIG, 7, 2, 3);
            add(l, EntityType.CHICKEN, 9, 2, 4);
            add(l, EntityType.RABBIT, 7, 2, 3);
            if (rain > 0.0f) add(l, EntityType.FOX, 3, 1, 2);
            if (rain < 0.2f) add(l, EntityType.HORSE, 2, 2, 3);
            add(l, modded("naturalist:deer"), 5, 1, 3);
        }
        return l;
    }

    /** Spawner list for a position on island land (null when it is not island land), for the generator's creature spawning. */
    public static WeightedRandomList<MobSpawnSettings.SpawnerData> spawnersAt(NovigenBiomeSource biomes, Holder<Biome> biome, BlockPos pos) {
        if (!NovigenIslandLife.isIslandLand(biomes, biome, pos.getX(), pos.getZ())) return null;
        double[] climate = biomes.climateAt(pos.getX(), pos.getZ());
        if (climate[0] < -0.4) return null; // polar islands stay empty
        List<MobSpawnSettings.SpawnerData> out = new ArrayList<>();
        for (Entry e : pool((float) climate[0], (float) climate[1])) {
            if (e.type.getCategory() == MobCategory.CREATURE) out.add(new MobSpawnSettings.SpawnerData(e.type, e.weight, e.min, e.max));
        }
        return out.isEmpty() ? null : WeightedRandomList.create(out);
    }

    /** First population of a freshly generated chunk: a few herds on the grass of an island. */
    public static void populateChunk(WorldGenRegion level, ChunkPos chunkPos, NovigenBiomeSource biomes, int seaLevel, RandomSource rand) {
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        if (rand.nextFloat() > 0.55f) return; // not every island chunk holds a herd
        ServerLevel server = level.getLevel();
        int groups = 1 + (rand.nextInt(3) == 0 ? 1 : 0);
        for (int g = 0; g < groups; g++) {
            for (int tries = 0; tries < 12; tries++) {
                int x = minX + 2 + rand.nextInt(12);
                int z = minZ + 2 + rand.nextInt(12);
                Holder<Biome> biome = biomes.getBiomeAtBlock(x, z);
                if (!NovigenIslandLife.isIslandLand(biomes, biome, x, z)) continue;
                int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                if (y <= seaLevel + 1) continue;
                BlockPos pos = new BlockPos(x, y, z);
                BlockState below = level.getBlockState(pos.below());
                if (!below.is(Blocks.GRASS_BLOCK) || !level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir()) continue;
                double[] climate = biomes.climateAt(x, z);
                if (climate[0] < -0.4) break;
                List<Entry> pool = pool((float) climate[0], (float) climate[1]);
                if (pool.isEmpty()) break;
                int total = 0;
                for (Entry e : pool) total += e.weight;
                int pick = rand.nextInt(total);
                Entry chosen = pool.get(0);
                for (Entry e : pool) {
                    pick -= e.weight;
                    if (pick < 0) { chosen = e; break; }
                }
                int count = chosen.min + rand.nextInt(chosen.max - chosen.min + 1);
                SpawnGroupData data = null;
                for (int i = 0; i < count; i++) {
                    int sx = Math.max(minX, Math.min(minX + 15, x + rand.nextInt(5) - 2));
                    int sz = Math.max(minZ, Math.min(minZ + 15, z + rand.nextInt(5) - 2));
                    int sy = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, sx, sz);
                    BlockPos sp = new BlockPos(sx, sy, sz);
                    if (sy <= seaLevel + 1 || !level.getBlockState(sp.below()).is(Blocks.GRASS_BLOCK)
                            || !level.getBlockState(sp).isAir() || !level.getBlockState(sp.above()).isAir()) continue;
                    net.minecraft.world.entity.Entity entity = chosen.type.create(server);
                    if (!(entity instanceof Mob mob)) continue;
                    mob.moveTo(sx + 0.5, sy, sz + 0.5, rand.nextFloat() * 360.0f, 0.0f);
                    DifficultyInstance diff = level.getCurrentDifficultyAt(sp);
                    data = mob.finalizeSpawn(level, diff, MobSpawnType.CHUNK_GENERATION, data, null);
                    level.addFreshEntityWithPassengers(mob);
                }
                break;
            }
        }
    }
}
