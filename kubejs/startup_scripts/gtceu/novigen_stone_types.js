// Novigen stone types as GregTech ore stone types: every TFC rock of Novigen gets its own ore block variant ('novigen_<rock>').
// Tag prefix route of the GTCEu Modern docs (Ore-Generation / Adding Stone Types). The base blocks are tagged minecraft:stone_ore_replaceables
// in server_scripts/novigen_stone_ore_tags.js so the veins can replace them.

const NOVIGEN_ROCKS = ["granite", "diorite", "gabbro", "rhyolite", "basalt", "andesite", "dacite", "shale", "claystone", "limestone", "conglomerate", "dolomite", "chert", "chalk", "quartzite", "slate", "phyllite", "schist", "gneiss", "marble"]

GTCEuStartupEvents.registry('gtceu:tag_prefix', event => {
    NOVIGEN_ROCKS.forEach(rock => {
        event.create('novigen_' + rock, 'ore')
            .stateSupplier(() => Block.getBlock('novigen:' + rock).defaultBlockState())
            .baseModelLocation('novigen:block/' + rock)
            .unificationEnabled(true)
            .materialIconType(GTMaterialIconType.ore)
            .generationCondition(ItemGenerationCondition.hasOreProperty)
    })
})
