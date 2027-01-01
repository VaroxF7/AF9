package com.ashfall.terrain.compat.dt;

import net.minecraft.resources.ResourceKey;
import com.dtteam.dynamictrees.api.registry.TypedRegistry;
import com.dtteam.dynamictrees.block.branch.BranchBlock;
import com.dtteam.dynamictrees.tree.family.Family;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** The branches of one kind of coral ("type": "ashfall_terrain:coral" in trees/ashfall_terrain/families). */
final class CoralFamily extends Family {

    static final TypedRegistry.EntryType<Family> TYPE = TypedRegistry.newType(CoralFamily::new);

    CoralFamily(Identifier name) {
        super(name);
    }

    @Override
    protected BranchBlock createBranch(Identifier name, BlockBehaviour.Properties properties) {
        return new CoralBranchBlock(name, properties);
    }

    @Override
    public boolean isWood() {
        return false;
    }

    @Override
    public boolean isFireProof() {
        return true;
    }

    @Override
    public MapColor getDefaultBranchMapColor() {
        return MapColor.COLOR_PINK;
    }

    @Override
    public ResourceKey<BlockSoundSet> getDefaultBranchSoundType() {
        return BlockSoundSets.CORAL_BLOCK;
    }
}
