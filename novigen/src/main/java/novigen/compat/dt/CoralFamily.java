package novigen.compat.dt;

import com.ferreusveritas.dynamictrees.api.registry.TypedRegistry;
import com.ferreusveritas.dynamictrees.block.branch.BranchBlock;
import com.ferreusveritas.dynamictrees.tree.family.Family;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;

/** The branches of one kind of coral ("type": "novigen:coral" in trees/novigen/families). */
final class CoralFamily extends Family {

    static final TypedRegistry.EntryType<Family> TYPE = TypedRegistry.newType(CoralFamily::new);

    CoralFamily(ResourceLocation name) {
        super(name);
    }

    @Override
    protected BranchBlock createBranchBlock(ResourceLocation name) {
        return new CoralBranchBlock(name, getProperties());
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
    public SoundType getDefaultBranchSoundType() {
        return SoundType.CORAL_BLOCK;
    }
}
