package com.tterrag.registrate.providers;

import com.tterrag.registrate.AbstractRegistrate;
import com.tterrag.registrate.providers.json.BlockStateProvider;
import com.tterrag.registrate.providers.json.ExistingFileHelper;
import com.tterrag.registrate.providers.json.MultiPartBlockStateBuilder;
import com.tterrag.registrate.providers.json.VariantBlockStateBuilder;
import net.minecraft.data.PackOutput;
import net.minecraft.world.level.block.Block;

import java.util.Optional;

/** Writes blockstates and block models as JSON, without going through the game's own model generators. */
public class RegistrateBlockstateProvider extends BlockStateProvider implements RegistrateProvider {

    private final AbstractRegistrate<?> parent;

    public RegistrateBlockstateProvider(AbstractRegistrate<?> parent, PackOutput output, ExistingFileHelper fileHelper) {
        super(output, parent.getModid(), fileHelper);
        this.parent = parent;
    }

    @Override
    protected void registerStatesAndModels() {
        parent.genData(ProviderType.BLOCKSTATE_JSON, this);
    }

    @Override
    public String getName() {
        return "Blockstates (JSON)";
    }

    public Optional<VariantBlockStateBuilder> getExistingVariantBuilder(Block block) {
        return Optional.ofNullable(registeredBlocks.get(block))
                .filter(VariantBlockStateBuilder.class::isInstance).map(VariantBlockStateBuilder.class::cast);
    }

    public Optional<MultiPartBlockStateBuilder> getExistingMultipartBuilder(Block block) {
        return Optional.ofNullable(registeredBlocks.get(block))
                .filter(MultiPartBlockStateBuilder.class::isInstance).map(MultiPartBlockStateBuilder.class::cast);
    }
}
