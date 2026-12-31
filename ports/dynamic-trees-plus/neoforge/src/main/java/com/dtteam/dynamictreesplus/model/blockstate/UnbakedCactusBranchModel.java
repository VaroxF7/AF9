package com.dtteam.dynamictreesplus.model.blockstate;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.model.block.CustomUnbakedBlockStateModel;

/**
 * The model of a cactus branch, as named by {@code "type": "dynamictreesplus:cactus"} in a block state file.
 */
public record UnbakedCactusBranchModel(Identifier barkTexture, Identifier ringsTexture) implements CustomUnbakedBlockStateModel {

    private static final MapCodec<UnbakedCactusBranchModel> TEXTURES_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Identifier.CODEC.fieldOf("bark").forGetter(UnbakedCactusBranchModel::barkTexture),
            Identifier.CODEC.fieldOf("rings").forGetter(UnbakedCactusBranchModel::ringsTexture)
    ).apply(i, UnbakedCactusBranchModel::new));

    public static final MapCodec<UnbakedCactusBranchModel> CODEC = TEXTURES_CODEC.codec().fieldOf("textures");

    @Override
    public MapCodec<? extends CustomUnbakedBlockStateModel> codec() {
        return CODEC;
    }

    @Override
    public void resolveDependencies(Resolver resolver) {}

    @Override
    public BlockStateModel bake(ModelBaker baker) {
        Material.Baked bark = baker.materials().get(new Material(barkTexture), barkTexture::toDebugFileName);
        Material.Baked rings = baker.materials().get(new Material(ringsTexture), ringsTexture::toDebugFileName);
        return new CactusBranchBlockStateModel(new CactusBranchGeometry(baker, bark, rings), bark);
    }

}
