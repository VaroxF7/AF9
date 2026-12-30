package com.ashfall.terrain.worldgen;

import java.util.List;

import com.mojang.serialization.Lifecycle;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import com.ashfall.terrain.util.OpenSimplexNoise;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubterraneanBeardifierTest {

    private static final int MIN_Y = -64;
    private static final int HEIGHT = 384;
    private static final int MAX_Y = MIN_Y + HEIGHT - 1;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
    }

    private static ProtoChunk newChunk() {
        MappedRegistry<Biome> biomeRegistry = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable(), false);
        Biome plains = new Biome.BiomeBuilder()
                .hasPrecipitation(true)
                .temperature(0.8f)
                .downfall(0.4f)
                .specialEffects(new BiomeSpecialEffects.Builder().waterColor(0).build())
                .mobSpawnSettings(MobSpawnSettings.EMPTY)
                .generationSettings(BiomeGenerationSettings.EMPTY)
                .build();
        biomeRegistry.register(Biomes.PLAINS, plains, RegistrationInfo.BUILT_IN);
        biomeRegistry.freeze();
        return new ProtoChunk(
                new ChunkPos(0, 0),
                UpgradeData.EMPTY,
                LevelHeightAccessor.create(MIN_Y, HEIGHT),
                PalettedContainerFactory.create(biomeRegistry),
                null);
    }

    @Test
    void carvesAncientCityCavernAndSolidifiesUnderlyingLavaAndWater() {
        ProtoChunk chunk = newChunk();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                chunk.setBlockState(p.set(lx, -64, lz), Blocks.BEDROCK.defaultBlockState(), 0);
                for (int y = -63; y <= 72; y++) {
                    if (y >= -56 && y <= -52) {
                        chunk.setBlockState(p.set(lx, y, lz), Blocks.LAVA.defaultBlockState(), 0);
                    } else if (y == -48) {
                        chunk.setBlockState(p.set(lx, y, lz), Blocks.WATER.defaultBlockState(), 0);
                    } else {
                        chunk.setBlockState(
                                p.set(lx, y, lz),
                                (y < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState(),
                                0);
                    }
                }
            }
        }

        BoundingBox cityRoom = new BoundingBox(3, -51, 3, 12, -39, 12);
        ObjectList<Beardifier.Rigid> rigids = new ObjectArrayList<>();
        rigids.add(new Beardifier.Rigid(cityRoom, TerrainAdjustment.BEARD_BOX, 0));

        SubterraneanBeardifier.Context ctx = new SubterraneanBeardifier.Context(
                new Beardifier(List.copyOf(rigids), List.of(), cityRoom.inflatedBy(Beardifier.BEARD_KERNEL_RADIUS)),
                List.of(new SubterraneanBeardifier.ClearBox(
                        cityRoom.minX(), cityRoom.maxX(), cityRoom.minY(), cityRoom.maxY(),
                        cityRoom.minZ(), cityRoom.maxZ())),
                List.of(),
                cityRoom.minY() - Beardifier.BEARD_KERNEL_RADIUS,
                cityRoom.maxY() + Beardifier.BEARD_KERNEL_RADIUS);

        SubterraneanBeardifier.applyToChunk(
                chunk, ctx, new OpenSimplexNoise(12345L), (wx, wz) -> 72, MIN_Y, MAX_Y);

        for (int y = -51; y <= -39; y++) {
            assertTrue(chunk.getBlockState(p.set(8, y, 8)).isAir(), "Expected cave air inside city at y=" + y);
        }
        assertTrue(chunk.getBlockState(p.set(8, -37, 8)).isAir(), "Expected arched headroom above ceiling");
        for (int y = -54; y <= -52; y++) {
            assertEquals(Blocks.DEEPSLATE, chunk.getBlockState(p.set(8, y, 8)).getBlock(),
                    "Expected solid deepslate foundation at y=" + y);
        }
        assertEquals(Blocks.BEDROCK, chunk.getBlockState(p.set(8, -64, 8)).getBlock());
        assertEquals(Blocks.STONE, chunk.getBlockState(p.set(8, 72, 8)).getBlock());
    }

    @Test
    void overlappingUpperBridgeDoesNotPlugLowerStreet() {
        ProtoChunk chunk = newChunk();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                for (int y = -63; y <= 70; y++) {
                    chunk.setBlockState(p.set(lx, y, lz), Blocks.DEEPSLATE.defaultBlockState(), 0);
                }
            }
        }

        BoundingBox street = new BoundingBox(2, -51, 2, 13, -44, 13);
        BoundingBox upperBridge = new BoundingBox(5, -40, 2, 10, -34, 13);
        ObjectList<Beardifier.Rigid> rigids = new ObjectArrayList<>();
        rigids.add(new Beardifier.Rigid(street, TerrainAdjustment.BEARD_BOX, 0));
        rigids.add(new Beardifier.Rigid(upperBridge, TerrainAdjustment.BEARD_BOX, 0));

        SubterraneanBeardifier.Context ctx = new SubterraneanBeardifier.Context(
                new Beardifier(List.copyOf(rigids), List.of(), new BoundingBox(2, -51, 2, 13, -34, 13).inflatedBy(Beardifier.BEARD_KERNEL_RADIUS)),
                List.of(
                        new SubterraneanBeardifier.ClearBox(
                                street.minX(), street.maxX(), street.minY(), street.maxY(),
                                street.minZ(), street.maxZ()),
                        new SubterraneanBeardifier.ClearBox(
                                upperBridge.minX(), upperBridge.maxX(), upperBridge.minY(), upperBridge.maxY(),
                                upperBridge.minZ(), upperBridge.maxZ())),
                List.of(),
                street.minY() - Beardifier.BEARD_KERNEL_RADIUS,
                upperBridge.maxY() + Beardifier.BEARD_KERNEL_RADIUS);

        SubterraneanBeardifier.applyToChunk(
                chunk, ctx, new OpenSimplexNoise(99L), (wx, wz) -> 70, MIN_Y, MAX_Y);

        for (int y = -51; y <= -44; y++) {
            assertTrue(chunk.getBlockState(p.set(8, y, 8)).isAir(),
                    "Lower street space must remain clear under upper bridge at y=" + y);
        }
    }

    @Test
    void detectsOnlySubterraneanBoundingBoxes() {
        BoundingBox deep = new BoundingBox(0, -51, 0, 16, -15, 16);
        BoundingBox surface = new BoundingBox(0, 68, 0, 16, 80, 16);
        assertTrue(SubterraneanBeardifier.isSubterranean(deep, (x, z) -> 70));
        assertFalse(SubterraneanBeardifier.isSubterranean(surface, (x, z) -> 70));
    }
}
