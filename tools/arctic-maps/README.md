# The maps of the Arctic

Makes the five landmass maps of Novigen's Arctic (`novigen/src/main/resources/novigen/arctic/arctic_0..4.nam`) out of the continent "The Arctic" of
[Sprez's Realistic Terrain Generator](https://github.com/sprezmods/sprezs-realistic-terrain-generator) (LGPL-3.0-only, see
[`docs/novigen-arctic-credits.md`](../../docs/novigen-arctic-credits.md)). Only needed to change the maps; the files are in the repository.

```
git clone https://github.com/sprezmods/sprezs-realistic-terrain-generator srtg
git -C srtg checkout efe853fe916db823ba2fdc03cff3f468ef644370
git -C srtg apply ../area.patch            # hands out the unrounded ground height and the ice of every column, changes nothing else
cargo build --release
i=0; for seed in 0 1907 99 8080 777; do ./target/release/arctic-maps map$i.bin $seed 8 1024 0 0; i=$((i+1)); done
python3 pack_maps.py ../../novigen/src/main/resources/novigen/arctic map0.bin map1.bin map2.bin map3.bin map4.bin
```

Seed 0 stands for the continent's own seed: map 0 is the landmass everybody who opens "The Arctic" in SRTG sees. The other seeds are more
landmasses of the same recipe, so two Arctics of one world are not the same.
