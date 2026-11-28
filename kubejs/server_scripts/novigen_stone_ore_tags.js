ServerEvents.tags('block', event => {
    ["granite", "diorite", "gabbro", "rhyolite", "basalt", "andesite", "dacite", "shale", "claystone", "limestone", "conglomerate", "dolomite", "chert", "chalk", "quartzite", "slate", "phyllite", "schist", "gneiss", "marble"].forEach(rock => {
        event.add('minecraft:stone_ore_replaceables', 'novigen:' + rock)
    })
})
