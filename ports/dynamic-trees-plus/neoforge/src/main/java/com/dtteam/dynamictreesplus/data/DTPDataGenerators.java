package com.dtteam.dynamictreesplus.data;

import com.dtteam.dynamictrees.data.builder.BasicLoaderBuilder;
import com.dtteam.dynamictrees.data.generator.DataGenerators;
import com.dtteam.dynamictreesplus.DynamicTreesPlus;
import com.dtteam.dynamictreesplus.block.mushroom.CapProperties;
import com.dtteam.dynamictreesplus.model.blockstate.UnbakedCactusBranchModel;

/**
 * Only call this in a data run: it loads classes a dedicated server does not have.
 */
public class DTPDataGenerators {

    public static void register() {
        DataGenerators.registerBlockModelGenerator(CapProperties.class, CapProperties.CAP_GENERATOR, CapStateGenerator::new);
        DataGenerators.registerBlockModelGenerator(CapProperties.class, CapProperties.CAP_CENTER_GENERATOR, CapCenterStateGenerator::new);

        BasicLoaderBuilder.loaderBuilders.put(DynamicTreesPlus.CACTUS, (textures, _) ->
                new BasicLoaderBuilder(() -> new UnbakedCactusBranchModel(textures.get("bark"), textures.get("rings"))));
    }

}
