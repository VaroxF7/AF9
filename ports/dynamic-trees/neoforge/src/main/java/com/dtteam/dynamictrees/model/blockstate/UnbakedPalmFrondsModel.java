package com.dtteam.dynamictrees.model.blockstate;

import com.dtteam.dynamictrees.utility.CoordUtils;
import com.mojang.blaze3d.platform.Transparency;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.model.block.CustomUnbakedBlockStateModel;
import org.joml.Vector3f;

/**
 * The hanging fronds of a palm, as the 1.20.1 version drew them ({@code LargePalmLeavesBakedModel} and its two smaller
 * versions). One model holds the fronds of one side of the crown: {@code direction} is the value of the property of the same
 * name of {@link com.dtteam.dynamictrees.block.leaves.PalmLeavesProperties.DynamicPalmLeavesBlock}, 1 to 8.
 */
public record UnbakedPalmFrondsModel(Size size, Identifier frond, int direction) implements CustomUnbakedBlockStateModel {

    public enum Size {
        LARGE(4, 3F, 15F), MEDIUM(3, 3F, 15F), SMALL(2, 2F, 10F);

        private final int passes;
        private final float length;
        private final float textureLength;
        private final MapCodec<UnbakedPalmFrondsModel> codec;

        Size(int passes, float length, float textureLength) {
            this.passes = passes;
            this.length = length;
            this.textureLength = textureLength;
            this.codec = RecordCodecBuilder.mapCodec(i -> i.group(
                    Identifier.CODEC.fieldOf("frond").codec().fieldOf("textures").forGetter(UnbakedPalmFrondsModel::frond),
                    Codec.intRange(1, 8).fieldOf("direction").forGetter(UnbakedPalmFrondsModel::direction)
            ).apply(i, (frond, direction) -> new UnbakedPalmFrondsModel(this, frond, direction)));
        }

        public MapCodec<UnbakedPalmFrondsModel> codec() {
            return codec;
        }

        /** Medium crowns have the top fronds only on the sides and the bottom ones only on the corners. */
        private boolean has(int pass, int side) {
            return this != MEDIUM || (pass != 0 || side % 2 == 0) && (pass != 2 || side % 2 != 0);
        }

        /** How far the two halves of a frond are folded. */
        private double fold() {
            return this == LARGE ? 0.8 : 1.2;
        }

        /** How far a frond hangs down, in radians. */
        private double droop(int pass, int side) {
            return switch (this) {
                case LARGE -> Math.PI * switch (pass) {
                    case 0 -> -0.29;
                    case 1 -> -0.06;
                    case 2 -> 0.16;
                    default -> 0.32;
                };
                case MEDIUM -> Math.PI * (pass == 2 ? 0.28 : pass == 1 ? 0.06 : -0.17);
                case SMALL -> Math.PI * (pass == 1 ? -0.17 : -0.3) + 0.1 * ((side + pass) % 3) - 0.05;
            };
        }

        /** How far a frond is turned out of the direction of its side, in parts of a half turn. */
        private double turn(int pass) {
            return switch (this) {
                case LARGE -> pass == 1 ? 0.185 : pass == 2 ? 0.08 : 0.005;
                case MEDIUM -> pass == 1 ? -0.065 : pass == 2 ? 0.08 : 0.005;
                case SMALL -> pass == 1 ? 0.185 : 0.005;
            };
        }

        private double height(int pass) {
            return this == SMALL ? (pass == 0 ? 1.0 : 1.15) : pass == 0 ? 0.125 : pass == 2 ? -0.125 : 0.0;
        }
    }

    @Override
    public MapCodec<? extends CustomUnbakedBlockStateModel> codec() {
        return size.codec();
    }

    @Override
    public void resolveDependencies(Resolver resolver) {}

    @Override
    public BlockStateModel bake(ModelBaker baker) {
        Material.Baked material = baker.materials().get(new Material(frond), frond::toDebugFileName);
        BakedQuad.MaterialInfo info = BakedQuad.MaterialInfo.of(material, Transparency.TRANSPARENT, 0, null, 0, false);
        QuadCollection.Builder quads = new QuadCollection.Builder();
        CoordUtils.Surround side = CoordUtils.Surround.values()[direction - 1];

        for (int pass = 0; pass < size.passes; pass++) {
            if (!size.has(pass, side.ordinal())) continue;
            for (int half = 0; half < 2; half++) {
                Vector3f lowTip = place(0F, size.length, pass, half, side);
                Vector3f highTip = place(1F, size.length, pass, half, side);
                Vector3f highBase = place(1F, 0F, pass, half, side);
                Vector3f lowBase = place(0F, 0F, pass, half, side);
                TextureAtlasSprite sprite = material.sprite();
                long uvLowTip = uv(sprite, size.textureLength, 4F);
                long uvHighTip = uv(sprite, size.textureLength, 0F);
                long uvHighBase = uv(sprite, 0F, 0F);
                long uvLowBase = uv(sprite, 0F, 4F);
                // both faces of the leaf
                quads.addUnculledFace(new BakedQuad(lowTip, highTip, highBase, lowBase, uvLowTip, uvHighTip, uvHighBase, uvLowBase,
                        facing(lowTip, highTip, highBase), info));
                quads.addUnculledFace(new BakedQuad(lowTip, lowBase, highBase, highTip, uvLowTip, uvLowBase, uvHighBase, uvHighTip,
                        facing(lowTip, lowBase, highBase), info));
            }
        }
        return new SingleVariant(new SimpleModelWrapper(quads.build(), false, material));
    }

    /** Folds, hangs and turns one corner of a frond and puts it next to the crown's centre. */
    private Vector3f place(float across, float along, int pass, int half, CoordUtils.Surround side) {
        float y = across;
        float z = along * 1.25F;

        double len = 0.75 - y;
        double angle = Math.atan2(0F, y) + Math.PI * (half == 1 ? size.fold() : -size.fold());
        float x = (float) (Math.sin(angle) * len);
        y = (float) (Math.cos(angle) * len);

        len = Math.sqrt(y * y + z * z);
        angle = Math.atan2(y, z) + size.droop(pass, side.ordinal());
        y = (float) (Math.sin(angle) * len);
        z = (float) (Math.cos(angle) * len);

        len = Math.sqrt(x * x + z * z);
        angle = Math.atan2(x, z) + (Math.PI / 4) * side.ordinal() + Math.PI * size.turn(pass);
        x = (float) (Math.sin(angle) * len);
        z = (float) (Math.cos(angle) * len);

        return new Vector3f(x + 0.5F + side.getOffset().getX(), (float) (y + size.height(pass)), z + 0.5F + side.getOffset().getZ());
    }

    private static long uv(TextureAtlasSprite sprite, float u, float v) {
        return UVPair.pack(sprite.getU(u / 16F), sprite.getV(v / 16F));
    }

    private static Direction facing(Vector3f a, Vector3f b, Vector3f c) {
        Vector3f normal = new Vector3f(c).sub(b).cross(new Vector3f(a).sub(b));
        return Direction.getApproximateNearest(normal.x, normal.y, normal.z);
    }

}
