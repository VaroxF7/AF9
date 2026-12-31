package com.ashfall.terrain.client;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.MultiPartBakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.RenderTypeGroup;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.IDynamicBakedModel;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import net.minecraftforge.client.model.geometry.IGeometryBakingContext;
import net.minecraftforge.client.model.geometry.IGeometryLoader;
import net.minecraftforge.client.model.geometry.IUnbakedGeometry;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import com.ashfall.terrain.block.IceEdgedBlock;

/**
 * Model loader {@code ashfall_terrain:spread}: a connected texture. One picture, {@code blocks} blocks wide and high, is laid over the world, and every block shows the part of it
 * that belongs to its position, so cracks and streaks run on from block to block. Two blocks whose pictures fit each other also meet without a seam.
 *
 * <p>JSON: {@code blocks}, the textures {@code all} and {@code particle}, and optionally {@code from} and {@code to} for a slab. Where the position is not known (items,
 * far terrain), the block shows the top left part of the picture. The pattern comes from the position alone and needs no block states.
 */
public final class SpreadModel implements IUnbakedGeometry<SpreadModel> {

    private static final ModelProperty<BlockPos> POSITION = new ModelProperty<>();

    private final int blocks;
    private final Vector3f from;
    private final Vector3f to;

    private SpreadModel(int blocks, Vector3f from, Vector3f to) {
        this.blocks = blocks;
        this.from = from;
        this.to = to;
    }

    static void register(ModelEvent.RegisterGeometryLoaders event) {
        event.register("spread", (IGeometryLoader<SpreadModel>) SpreadModel::read);
    }

    /** Forge does not ask the parts of a multipart block state for their data, so the block itself has to tell them where it stands. */
    static void passPositionOn(ModelEvent.ModifyBakingResult event) {
        event.getModels().replaceAll((id, model) -> model instanceof MultiPartBakedModel && id.getNamespace().equals("ashfall_terrain")
                && BuiltInRegistries.BLOCK.get(new ResourceLocation(id.getNamespace(), id.getPath())) instanceof IceEdgedBlock ? new Placed(model) : model);
    }

    private static final class Placed extends BakedModelWrapper<BakedModel> {
        private Placed(BakedModel parts) {
            super(parts);
        }

        @Override
        public @NotNull ModelData getModelData(@NotNull BlockAndTintGetter level, @NotNull BlockPos pos, @NotNull BlockState state, @NotNull ModelData data) {
            return data.derive().with(POSITION, pos.immutable()).build();
        }
    }

    private static SpreadModel read(JsonObject json, JsonDeserializationContext context) {
        int blocks = GsonHelper.getAsInt(json, "blocks");
        if (blocks < 1 || blocks > 16) {
            throw new JsonParseException("ashfall_terrain:spread: blocks must be 1 to 16, not " + blocks);
        }
        return new SpreadModel(blocks, corner(json, "from", 0), corner(json, "to", 16));
    }

    private static Vector3f corner(JsonObject json, String key, float otherwise) {
        if (!json.has(key)) {
            return new Vector3f(otherwise);
        }
        var values = GsonHelper.getAsJsonArray(json, key);
        return new Vector3f(values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat());
    }

    @Override
    public BakedModel bake(IGeometryBakingContext context, ModelBaker baker, Function<Material, TextureAtlasSprite> sprites, ModelState state, ItemOverrides overrides,
                           ResourceLocation name) {
        TextureAtlasSprite picture = sprites.apply(context.getMaterial("all"));
        ResourceLocation hint = context.getRenderTypeHint();
        RenderTypeGroup layer = hint == null ? RenderTypeGroup.EMPTY : context.getRenderType(hint);
        FaceBakery bakery = new FaceBakery();
        float part = 16f / blocks;
        BakedQuad[][] quads = new BakedQuad[6][blocks * blocks];
        for (Direction side : Direction.values()) {
            float[] uv = faceUv(side);
            Direction cull = atBorder(side) ? side : null;
            for (int row = 0; row < blocks; row++) {
                for (int column = 0; column < blocks; column++) {
                    float[] shown = {(column + uv[0] / 16) * part, (row + uv[1] / 16) * part, (column + uv[2] / 16) * part, (row + uv[3] / 16) * part};
                    quads[side.ordinal()][row * blocks + column] = bakery.bakeQuad(from, to, new BlockElementFace(cull, -1, "all", new BlockFaceUV(shown, 0)), picture, side,
                            new Upright(), null, true, name);
                }
            }
        }
        boolean[] culled = new boolean[6];
        for (Direction side : Direction.values()) {
            culled[side.ordinal()] = atBorder(side);
        }
        return new Baked(blocks, quads, culled, sprites.apply(context.getMaterial("particle")), context.getTransforms(), overrides, context.useAmbientOcclusion(),
                context.useBlockLight(), layer);
    }

    /** The model is never turned: the picture belongs to the world, not to the block. */
    private static final class Upright implements ModelState {
        @Override
        public Transformation getRotation() {
            return Transformation.identity();
        }
    }

    /** The part of a block's face that the box covers, in the directions the game shows textures (0 to 16, rows from the top). */
    private float[] faceUv(Direction side) {
        return switch (side) {
            case DOWN -> new float[] {from.x, 16 - to.z, to.x, 16 - from.z};
            case UP -> new float[] {from.x, from.z, to.x, to.z};
            case NORTH -> new float[] {16 - to.x, 16 - to.y, 16 - from.x, 16 - from.y};
            case SOUTH -> new float[] {from.x, 16 - to.y, to.x, 16 - from.y};
            case WEST -> new float[] {from.z, 16 - to.y, to.z, 16 - from.y};
            case EAST -> new float[] {16 - to.z, 16 - to.y, 16 - from.z, 16 - from.y};
        };
    }

    private boolean atBorder(Direction side) {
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

    private static final class Baked implements IDynamicBakedModel {
        private final int blocks;
        /** One list per side and part, made once: chunks are built on several threads and ask for them all the time. */
        private final List<List<BakedQuad>> quads = new ArrayList<>();
        private final boolean[] culled;
        private final TextureAtlasSprite particle;
        private final ItemTransforms transforms;
        private final ItemOverrides overrides;
        private final boolean ambientOcclusion;
        private final boolean blockLight;
        private final RenderTypeGroup layer;

        private Baked(int blocks, BakedQuad[][] quads, boolean[] culled, TextureAtlasSprite particle, ItemTransforms transforms, ItemOverrides overrides,
                      boolean ambientOcclusion, boolean blockLight, RenderTypeGroup layer) {
            this.blocks = blocks;
            for (BakedQuad[] side : quads) {
                for (BakedQuad quad : side) {
                    this.quads.add(List.of(quad));
                }
            }
            this.culled = culled;
            this.particle = particle;
            this.transforms = transforms;
            this.overrides = overrides;
            this.ambientOcclusion = ambientOcclusion;
            this.blockLight = blockLight;
            this.layer = layer;
        }

        @Override
        public @NotNull ModelData getModelData(@NotNull BlockAndTintGetter level, @NotNull BlockPos pos, @NotNull BlockState state, @NotNull ModelData data) {
            return data.derive().with(POSITION, pos.immutable()).build();
        }

        @Override
        public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, @NotNull RandomSource random, @NotNull ModelData data,
                                                 @Nullable RenderType renderType) {
            BlockPos pos = data.get(POSITION);
            if (side != null) {
                return culled[side.ordinal()] ? shown(side, pos) : List.of();
            }
            List<BakedQuad> inside = List.of();
            for (Direction face : Direction.values()) {
                if (!culled[face.ordinal()]) {
                    if (inside.isEmpty()) {
                        inside = new ArrayList<>(2);
                    }
                    inside.addAll(shown(face, pos));
                }
            }
            return inside;
        }

        private List<BakedQuad> shown(Direction side, @Nullable BlockPos pos) {
            int part = pos == null ? 0 : part(side, pos.getX(), pos.getY(), pos.getZ(), blocks);
            return quads.get(side.ordinal() * blocks * blocks + part);
        }

        @Override
        public @NotNull ChunkRenderTypeSet getRenderTypes(@NotNull BlockState state, @NotNull RandomSource random, @NotNull ModelData data) {
            return layer.isEmpty() ? IDynamicBakedModel.super.getRenderTypes(state, random, data) : ChunkRenderTypeSet.of(layer.block());
        }

        @Override
        public @NotNull List<RenderType> getRenderTypes(@NotNull ItemStack stack, boolean fabulous) {
            return layer.isEmpty() ? IDynamicBakedModel.super.getRenderTypes(stack, fabulous) : List.of(fabulous ? layer.entityFabulous() : layer.entity());
        }

        @Override
        public boolean useAmbientOcclusion() {
            return ambientOcclusion;
        }

        @Override
        public boolean isGui3d() {
            return true;
        }

        @Override
        public boolean usesBlockLight() {
            return blockLight;
        }

        @Override
        public boolean isCustomRenderer() {
            return false;
        }

        @Override
        public @NotNull TextureAtlasSprite getParticleIcon() {
            return particle;
        }

        @Override
        public @NotNull ItemTransforms getTransforms() {
            return transforms;
        }

        @Override
        public @NotNull ItemOverrides getOverrides() {
            return overrides;
        }
    }
}
