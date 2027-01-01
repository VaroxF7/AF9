package com.ashfall.terrain.client;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.math.Quadrant;
import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelDebugName;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.resources.model.cuboid.FaceBakery;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.TextureSlots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.model.AbstractUnbakedModel;
import net.neoforged.neoforge.client.model.DynamicBlockStateModel;
import net.neoforged.neoforge.client.model.ExtendedUnbakedGeometry;
import net.neoforged.neoforge.client.model.StandardModelParameters;
import net.neoforged.neoforge.client.model.UnbakedModelLoader;
import net.neoforged.neoforge.client.model.block.CustomUnbakedBlockStateModel;
import net.neoforged.neoforge.client.registries.NeoForgeClientRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Model loader {@code ashfall_terrain:spread}: a connected texture. One picture, {@code blocks} blocks wide and high, is laid over the world, and every block shows the part of it
 * that belongs to its position, so cracks and streaks run on from block to block. Two blocks whose pictures fit each other also meet without a seam.
 *
 * <p>JSON: {@code blocks}, the textures {@code all} and {@code particle}, and optionally {@code from} and {@code to} for a slab. Where the position is not known (items,
 * far terrain), the block shows the top left part of the picture. The pattern comes from the position alone and needs no block states.
 *
 * <p>The game gives the position to the models of block states only, so a block state file has to name such a model with {@code "type": "ashfall_terrain:spread"} beside
 * {@code "model"}, also in the parts of a multipart file. Without the type the block shows the top left part everywhere.
 */
public final class SpreadModel extends AbstractUnbakedModel {

    private static final Identifier NAME = Identifier.fromNamespaceAndPath("ashfall_terrain", "spread");

    private final Spread spread;

    private SpreadModel(StandardModelParameters parameters, Spread spread) {
        super(parameters);
        this.spread = spread;
    }

    static void register(IEventBus modBus) {
        modBus.addListener((RegisterEvent event) -> {
            event.register(NeoForgeClientRegistries.Keys.UNBAKED_MODEL_LOADER, NAME, () -> (UnbakedModelLoader<SpreadModel>) SpreadModel::read);
            event.register(NeoForgeClientRegistries.Keys.BLOCK_STATE_MODEL_TYPE, NAME, () -> Placed.CODEC);
        });
    }

    private static SpreadModel read(JsonObject json, JsonDeserializationContext context) {
        int blocks = GsonHelper.getAsInt(json, "blocks");
        if (blocks < 1 || blocks > 16) {
            throw new JsonParseException("ashfall_terrain:spread: blocks must be 1 to 16, not " + blocks);
        }
        return new SpreadModel(StandardModelParameters.parse(json, context), new Spread(blocks, corner(json, "from", 0), corner(json, "to", 16)));
    }

    private static Vector3f corner(JsonObject json, String key, float otherwise) {
        if (!json.has(key)) {
            return new Vector3f(otherwise);
        }
        var values = GsonHelper.getAsJsonArray(json, key);
        return new Vector3f(values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat());
    }

    @Override
    public UnbakedGeometry geometry() {
        return spread;
    }

    /** The box and how many blocks the picture covers. On its own it bakes to the top left part. */
    private record Spread(int blocks, Vector3f from, Vector3f to) implements ExtendedUnbakedGeometry {
        @Override
        public QuadCollection bake(TextureSlots textures, ModelBaker baker, ModelState state, ModelDebugName name, ContextMap properties) {
            Material.Baked picture = baker.materials().resolveSlot(textures, "all", name);
            QuadCollection.Builder quads = new QuadCollection.Builder();
            for (Direction side : Direction.values()) {
                BakedQuad quad = quad(baker, picture, side, 0, 0, state);
                if (atBorder(side, from, to)) {
                    quads.addCulledFace(Direction.rotate(state.transformation().getMatrix(), side), quad);
                } else {
                    quads.addUnculledFace(quad);
                }
            }
            return quads.build();
        }

        private BakedQuad quad(ModelBaker baker, Material.Baked picture, Direction side, int row, int column, ModelState state) {
            float part = 16f / blocks;
            float[] uv = faceUv(side, from, to);
            CuboidFace.UVs shown = new CuboidFace.UVs((column + uv[0] / 16) * part, (row + uv[1] / 16) * part, (column + uv[2] / 16) * part, (row + uv[3] / 16) * part);
            CuboidFace face = new CuboidFace(atBorder(side, from, to) ? side : null, CuboidFace.NO_TINT, "all", shown, Quadrant.R0);
            return FaceBakery.bakeQuad(baker, from, to, face, picture, side, state, null, null, 0);
        }
    }

    /** The model in a block state file. The model is never turned: the picture belongs to the world, not to the block. */
    private record Placed(Identifier model) implements CustomUnbakedBlockStateModel {
        private static final MapCodec<Placed> CODEC = Identifier.CODEC.fieldOf("model").xmap(Placed::new, Placed::model);

        @Override
        public MapCodec<Placed> codec() {
            return CODEC;
        }

        @Override
        public void resolveDependencies(Resolver resolver) {
            resolver.markDependency(model);
        }

        @Override
        public BlockStateModel bake(ModelBaker baker) {
            ResolvedModel resolved = baker.getModel(model);
            if (!(resolved.getTopGeometry() instanceof Spread spread)) {
                throw new IllegalArgumentException("ashfall_terrain:spread: " + model + " is not a model of this kind");
            }
            TextureSlots textures = resolved.getTopTextureSlots();
            Material.Baked picture = baker.materials().resolveSlot(textures, "all", resolved);
            int blocks = spread.blocks;
            List<List<BakedQuad>> quads = new ArrayList<>(6 * blocks * blocks);
            boolean[] culled = new boolean[6];
            int flags = 0;
            for (Direction side : Direction.values()) {
                culled[side.ordinal()] = atBorder(side, spread.from, spread.to);
                for (int row = 0; row < blocks; row++) {
                    for (int column = 0; column < blocks; column++) {
                        BakedQuad quad = spread.quad(baker, picture, side, row, column, BlockModelRotation.IDENTITY);
                        flags |= quad.materialInfo().flags();
                        quads.add(List.of(quad));
                    }
                }
            }
            return new Baked(blocks, quads, culled, resolved.resolveParticleMaterial(textures, baker), resolved.getTopAmbientOcclusion(), flags);
        }
    }

    /** The part of a block's face that the box covers, in the directions the game shows textures (0 to 16, rows from the top). */
    private static float[] faceUv(Direction side, Vector3f from, Vector3f to) {
        return switch (side) {
            case DOWN -> new float[] {from.x, 16 - to.z, to.x, 16 - from.z};
            case UP -> new float[] {from.x, from.z, to.x, to.z};
            case NORTH -> new float[] {16 - to.x, 16 - to.y, 16 - from.x, 16 - from.y};
            case SOUTH -> new float[] {from.x, 16 - to.y, to.x, 16 - from.y};
            case WEST -> new float[] {from.z, 16 - to.y, to.z, 16 - from.y};
            case EAST -> new float[] {16 - to.z, 16 - to.y, 16 - from.z, 16 - from.y};
        };
    }

    private static boolean atBorder(Direction side, Vector3f from, Vector3f to) {
        return switch (side) {
            case DOWN -> from.y <= 0;
            case UP -> to.y >= 16;
            case NORTH -> from.z <= 0;
            case SOUTH -> to.z >= 16;
            case WEST -> from.x <= 0;
            case EAST -> to.x >= 16;
        };
    }

    /** The part of the picture (row times blocks plus column) that a face shows at a position. Both run in the directions the game shows textures. */
    static int part(Direction side, int x, int y, int z, int blocks) {
        int column = switch (side) {
            case DOWN, UP, SOUTH -> x;
            case NORTH -> -1 - x;
            case WEST -> z;
            case EAST -> -1 - z;
        };
        int row = switch (side) {
            case UP -> z;
            case DOWN -> -1 - z;
            default -> -1 - y;
        };
        return Math.floorMod(row, blocks) * blocks + Math.floorMod(column, blocks);
    }

    /** Holds one list per side and part, made once: chunks are built on several threads and ask for them all the time. */
    private static final class Baked implements DynamicBlockStateModel {
        private final int blocks;
        private final List<List<BakedQuad>> quads;
        private final boolean[] culled;
        private final Material.Baked particle;
        private final boolean ambientOcclusion;
        private final int flags;

        private Baked(int blocks, List<List<BakedQuad>> quads, boolean[] culled, Material.Baked particle, boolean ambientOcclusion, int flags) {
            this.blocks = blocks;
            this.quads = quads;
            this.culled = culled;
            this.particle = particle;
            this.ambientOcclusion = ambientOcclusion;
            this.flags = flags;
        }

        private Shown at(BlockPos pos) {
            return new Shown(this, Math.floorMod(pos.getX(), blocks), Math.floorMod(pos.getY(), blocks), Math.floorMod(pos.getZ(), blocks));
        }

        @Override
        public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockStateModelPart> parts) {
            parts.add(at(pos));
        }

        /** Where the position is not known: the top left part on every side, as an item shows it. */
        @Override
        public void collectParts(RandomSource random, List<BlockStateModelPart> parts) {
            parts.add(new Shown(this, -1, -1, -1));
        }

        @Override
        public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
            return at(pos);
        }

        @Override
        public Material.Baked particleMaterial() {
            return particle;
        }

        @Override
        public int materialFlags() {
            return flags;
        }
    }

    /** What the block at a position shows; the position is taken modulo the size of the picture, so that equal looks are equal objects. */
    private record Shown(Baked model, int x, int y, int z) implements BlockStateModelPart {
        @Override
        public List<BakedQuad> getQuads(@Nullable Direction side) {
            if (side != null) {
                return model.culled[side.ordinal()] ? shown(side) : List.of();
            }
            List<BakedQuad> inside = List.of();
            for (Direction face : Direction.values()) {
                if (!model.culled[face.ordinal()]) {
                    if (inside.isEmpty()) {
                        inside = new ArrayList<>(2);
                    }
                    inside.addAll(shown(face));
                }
            }
            return inside;
        }

        private List<BakedQuad> shown(Direction side) {
            int part = x < 0 ? 0 : part(side, x, y, z, model.blocks);
            return model.quads.get(side.ordinal() * model.blocks * model.blocks + part);
        }

        @Override
        public boolean useAmbientOcclusion() {
            return model.ambientOcclusion;
        }

        @Override
        public Material.Baked particleMaterial() {
            return model.particle;
        }

        @Override
        public int materialFlags() {
            return model.flags;
        }
    }
}
