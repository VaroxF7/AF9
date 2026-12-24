// Writes the ground height and the glacier ice of one landmass of "The Arctic" as raw little endian f32 grids (heights, then ice).
// arctic-maps <out file> <seed, 0 for the continent's own> <blocks per grid point> <grid points along a side> <first x> <first z>
use std::io::Write;
use terrain_core::*;

fn main() {
    let args: Vec<String> = std::env::args().collect();
    let number = |i: usize| args[i].parse::<i64>().unwrap();
    let file: serde_json::Value = serde_json::from_str(&std::fs::read_to_string("srtg/biomes/the_arctic.json").unwrap()).unwrap();
    let mut biome: Biome = serde_json::from_value(file["biome"].clone()).unwrap();
    biome.water.icebergs = 0.0; // Novigen has its own
    let mut settings = Settings { palette: vec![biome], ..Settings::default() };
    settings.continent = serde_json::from_value(file["continent"].clone()).unwrap();
    settings.world = serde_json::from_value(file["world"].clone()).unwrap();
    settings.seed = if number(2) == 0 { file["seed"].as_u64().unwrap() as u32 } else { number(2) as u32 };
    let continent = Continent::build(&settings);
    let n = number(4) as usize;
    let area = generate_area_strided(&continent, &settings, number(5) as i32, number(6) as i32, n, n, number(3) as i32);
    let mut out = std::io::BufWriter::new(std::fs::File::create(&args[1]).unwrap());
    for value in area.raw_h.iter().chain(&area.ice) {
        out.write_all(&value.to_le_bytes()).unwrap();
    }
    println!("seed {} size {} lowest {} highest {}", settings.seed, continent.size(), area.stats.min_y, area.stats.max_y);
}
