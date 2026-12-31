package com.ashfall.lod.world;

import com.ashfall.lod.storage.RocksDbSectionStore;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The block states and biomes of one LOD database, with the small numbers that stand for them in the voxels.
 *
 * <p>The numbers are written to the database by name, so they stay valid when mods are added or removed. A block that no
 * longer exists keeps its number and is drawn as air.
 */
public final class LodPalette {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/palette");
    private static final String MODEL_KEY = "model.";
    private static final String BIOME_KEY = "biome.";
    private static final int UNKNOWN = -1;

    private final RocksDbSectionStore store;
    private final Map<String, Integer> biomeIds = new HashMap<>();
    /** Model id per block state registry id, or {@link #UNKNOWN}. */
    private volatile int[] idByState;
    private volatile BlockState[] states = new BlockState[256];
    private volatile byte[] kinds = new byte[256];
    private volatile int modelCount = 1;
    private volatile String[] biomes = new String[64];
    private volatile int biomeCount;
    private boolean fullReported;

    LodPalette(RocksDbSectionStore store) throws IOException {
        this.store = store;
        this.idByState = new int[Block.BLOCK_STATE_REGISTRY.size()];
        Arrays.fill(idByState, UNKNOWN);
        states[0] = Blocks.AIR.defaultBlockState();
        for (int id = 1; id < LodVoxel.MAX_MODELS; id++) {
            Optional<String> name = store.getMetadata(MODEL_KEY + id);
            if (name.isEmpty()) {
                break;
            }
            addModel(id, parse(name.get()));
        }
        for (int id = 0; id < LodVoxel.MAX_BIOMES; id++) {
            Optional<String> name = store.getMetadata(BIOME_KEY + id);
            if (name.isEmpty()) {
                break;
            }
            addBiome(id, name.get());
        }
    }

    private static BlockState parse(String name) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, name, false).blockState();
        } catch (CommandSyntaxException e) {
            return null;
        }
    }

    private void addModel(int id, BlockState state) {
        if (id >= states.length) {
            states = Arrays.copyOf(states, states.length * 2);
            kinds = Arrays.copyOf(kinds, kinds.length * 2);
        }
        states[id] = state != null ? state : Blocks.AIR.defaultBlockState();
        kinds[id] = state != null ? VoxelKind.of(state) : VoxelKind.AIR;
        if (state != null) {
            int registryId = Block.BLOCK_STATE_REGISTRY.getId(state);
            if (registryId >= 0 && registryId < idByState.length) {
                idByState[registryId] = id;
            }
        }
        modelCount = id + 1;
    }

    private void addBiome(int id, String name) {
        if (id >= biomes.length) {
            biomes = Arrays.copyOf(biomes, biomes.length * 2);
        }
        biomes[id] = name;
        biomeIds.put(name, id);
        biomeCount = id + 1;
    }

    /** @return the number of a block, 0 when the LOD draws nothing for it */
    public int modelId(BlockState state) {
        int registryId = Block.BLOCK_STATE_REGISTRY.getId(state);
        int[] ids = idByState;
        if (registryId < 0 || registryId >= ids.length) {
            return 0;
        }
        int id = ids[registryId];
        return id != UNKNOWN ? id : register(state, registryId);
    }

    private synchronized int register(BlockState state, int registryId) {
        int known = idByState[registryId];
        if (known != UNKNOWN) {
            return known;
        }
        BlockState drawn = VoxelKind.drawn(state);
        if (drawn != state) {
            return idByState[registryId] = modelId(drawn);
        }
        if (VoxelKind.of(state) == VoxelKind.AIR) {
            return idByState[registryId] = 0;
        }
        int id = modelCount;
        if (id >= LodVoxel.MAX_MODELS) {
            if (!fullReported) {
                fullReported = true;
                LOGGER.warn("This world uses more than {} different block states, further ones are missing in the LOD", id);
            }
            return 0;
        }
        try {
            store.putMetadata(MODEL_KEY + id, BlockStateParser.serialize(state));
        } catch (IOException e) {
            LOGGER.error("Cannot store the block state {}", state, e);
            return 0;
        }
        addModel(id, state);
        return id;
    }

    public synchronized int biomeId(Holder<Biome> biome) {
        String name = biome.unwrapKey().map(key -> key.identifier().toString()).orElse("minecraft:plains");
        Integer known = biomeIds.get(name);
        if (known != null) {
            return known;
        }
        int id = biomeCount;
        if (id >= LodVoxel.MAX_BIOMES) {
            return 0;
        }
        try {
            store.putMetadata(BIOME_KEY + id, name);
        } catch (IOException e) {
            LOGGER.error("Cannot store the biome {}", name, e);
            return 0;
        }
        addBiome(id, name);
        return id;
    }

    public int modelCount() {
        return modelCount;
    }

    public BlockState state(int model) {
        BlockState[] all = states;
        BlockState state = model < all.length ? all[model] : null;
        return state != null ? state : Blocks.AIR.defaultBlockState();
    }

    /** @return one of the {@link VoxelKind} constants */
    public byte kind(int model) {
        byte[] all = kinds;
        return model < all.length ? all[model] : VoxelKind.AIR;
    }

    public int biomeCount() {
        return biomeCount;
    }

    /** @return the registry name of a biome number */
    public String biomeName(int biome) {
        return biomes[biome];
    }
}
