//! Content embedded at build time from the repository (docs/*.md, README.md).
include!(concat!(env!("OUT_DIR"), "/content_gen.rs"));

/// Wiki category of a doc, with its accent colour.
pub fn category(stem: &str) -> (&'static str, u32) {
    const RULES: &[(&str, &str, u32)] = &[
        ("semiconductor|transistor|litho|ceramic-board|wire-spool|large-wiremill|computation|hpca|datacenter|dynamic-recipes|ae2", "Chips and computing", 0x2DD4FF),
        ("chem|polymer|distill|oil|refriger|lithium|lesolite|lapis|green|water|rubber|drilling|pcb|solder|bio-vat|certus", "Chemistry and processing", 0x62D98A),
        ("platinum|rare-earth|alloy|superalloy|quantanium|ceranium|titanium|uhv|naquadah|orbital-casing", "Metals and materials", 0xF2C94C),
        ("space|orbital|planetary|asteroid|atmospheric|elevator", "Space and orbit", 0xB24BF3),
        ("fission|fusion|nuclear|reactor|dtpf|electric|auxiliary|supersym", "Power and reactors", 0xFF6B6B),
        ("novigen|noviux|streams|weathering|tectonic", "World and rendering", 0x4DA3FF),
        ("multiblock|design|agriculture|starter|early|tinkers|recipe-logic|review", "Design and guides", 0xFF8FD1),
    ];
    for (keys, name, color) in RULES {
        if keys.split('|').any(|k| stem.contains(k)) {
            return (name, *color);
        }
    }
    ("Other notes", 0x9AA0B8)
}

pub const CATEGORY_ORDER: &[&str] = &[
    "Design and guides",
    "Chips and computing",
    "Chemistry and processing",
    "Metals and materials",
    "Space and orbit",
    "Power and reactors",
    "World and rendering",
    "Other notes",
];
