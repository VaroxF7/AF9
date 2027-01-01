package com.ashfall.terrain.worldgen;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.ref.SoftReference;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReferenceArray;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.block.BaseCoralPlantTypeBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.ashfall.terrain.block.HangingIceBlock;

/**
 * A piece of landscape made by hand or by a tool and placed by the world generator, like Hytale's prefabs. It is read from a Sponge schematic (.schem, what WorldEdit
 * saves) in {@code data/ashfall_terrain/prefabs}, so any build can be dropped in: the schematic's offset says how many of its layers lie in the ground.
 *
 * <p>Read once and never changed, so all threads may use it. A prefab is asked for single columns ({@link #column}), which makes it the same whichever chunk is generated
 * first, and lets Noviux SeedGen build it too.</p>
 */
final class TerraPrefab implements TerraRockSource {

    /** Ways to set a prefab: four turns, each also mirrored. */
    static final int TURNS = 8;

    final String name;
    final int width, height, length;
    /** the first layer above the ground */
    final int ground;
    /** [turn][palette index] */
    private final BlockState[][] states;
    /** [palette index], as read */
    private final BlockState[] plain;
    /** the same rock in the stone and under the snow or ice of other countries, by look, made when it is first set there; given back when memory runs short */
    private final AtomicReferenceArray<SoftReference<TerraPrefab>> dressed = new AtomicReferenceArray<>(TerraRockLook.values().length);
    /** the palette index of each block, column after column, from the lowest layer up */
    private final short[] cells;
    /**
     * Of each column: the layers from {@code loose} to under {@code end} lie on the ground (sand, a small stone, plants) and follow it up and down; -1 if nothing does. They are
     * parted from the rock in the ground below them by a gap. All other layers are the rock itself, which goes on below the ground and stays where it is, in one piece.
     */
    private final short[] loose, end;
    /** of each column with something loose: the layer over the rock in the ground below it, 0 if there is none */
    private final short[] root;
    /** of each column: the layer over its highest block, 0 if it is empty */
    private final short[] tops;

    /** @param cells the palette index of each block, column after column ({@code x * length + z}), from the lowest layer up */
    TerraPrefab(String name, int width, int height, int length, int ground, BlockState[] plain, short[] cells) {
        this.name = name;
        this.width = width;
        this.height = height;
        this.length = length;
        this.ground = ground;
        this.plain = plain;
        this.cells = cells;
        states = new BlockState[TURNS][plain.length];
        for (int turn = 0; turn < TURNS; turn++) {
            for (int i = 0; i < plain.length; i++) {
                if (plain[i] == null || plain[i].isAir()) continue; // null: nothing
                states[turn][i] = (turn >= 4 ? plain[i].mirror(Mirror.FRONT_BACK) : plain[i]).rotate(Rotation.values()[turn & 3]);
            }
        }
        loose = new short[width * length];
        end = new short[width * length];
        root = new short[width * length];
        tops = new short[width * length];
        for (int c = 0; c < tops.length; c++) {
            for (int y = height; y > 0 && tops[c] == 0; y--) if (at(c, y - 1) != null) tops[c] = (short) y;
            int low = Math.min(ground, height), y = ground;
            while (low > 0 && at(c, low - 1) != null) low--;
            while (y < height && at(c, y) != null && !plant(at(c, y))) y++;
            while (y < height && plant(at(c, y))) y++; // rock over a plant is an overhang
            boolean lies = low > 0 && low < y;
            loose[c] = (short) (lies ? low : -1);
            end[c] = (short) y;
            for (int i = low; lies && i > 0 && root[c] == 0; i--) if (at(c, i - 1) != null) root[c] = (short) i;
        }
        dropLoose();
    }

    /** The block of a column as the prefab was made, not turned; null: nothing. */
    private BlockState at(int column, int y) {
        return states[0][cells[column * height + y]];
    }

    private static TerraPrefab read(String name, CompoundTag tag) {
        int width = tag.getShortOr("Width", (short) 0) & 0xFFFF, height = tag.getShortOr("Height", (short) 0) & 0xFFFF, length = tag.getShortOr("Length", (short) 0) & 0xFFFF;
        int[] offset = tag.getIntArray("Offset").orElseGet(() -> new int[0]);
        int ground = offset.length == 3 ? Math.max(0, Math.min(height, -offset[1])) : 0;
        CompoundTag palette = tag.getCompoundOrEmpty("Palette");
        BlockState[] plain = new BlockState[palette.keySet().stream().mapToInt(key -> palette.getIntOr(key, 0)).max().orElse(0) + 1];
        for (String key : palette.keySet()) plain[palette.getIntOr(key, 0)] = state(key);
        if (plain[0] != null && !plain[0].isAir()) throw new IllegalStateException("Prefab " + name + ": the first entry of the palette must be air");
        short[] cells = new short[width * length * height];
        byte[] data = tag.getByteArray("BlockData").orElseThrow();
        int at = 0;
        for (int y = 0; y < height; y++) {
            for (int z = 0; z < length; z++) {
                for (int x = 0; x < width; x++) {
                    int id = 0, shift = 0;
                    byte b;
                    do {
                        b = data[at++];
                        id |= (b & 127) << shift;
                        shift += 7;
                    } while (b < 0);
                    cells[(x * length + z) * height + y] = (short) id;
                }
            }
        }
        return new TerraPrefab(name, width, height, length, ground, plain, cells);
    }

    /** This rock as it is in another country. */
    TerraPrefab in(TerraRockLook look) {
        if (look == TerraRockLook.PLAIN) return this;
        SoftReference<TerraPrefab> kept = dressed.get(look.ordinal());
        TerraPrefab made = kept == null ? null : kept.get();
        if (made == null) { // two threads may both make it: the same rock
            BlockState[] stones = Arrays.stream(plain).map(look::dress).toArray(BlockState[]::new);
            TerraRockCover cover = new TerraRockCover(width, height, length, ground, stones, cells);
            cover.lay(look.cover);
            made = new TerraPrefab(name + " " + look, width, cover.height, length, ground, cover.palette(), cover.cells);
            dressed.set(look.ordinal(), new SoftReference<>(made));
        }
        return made;
    }

    /**
     * Takes away overhanging blocks that are joined to the rest only by what lies loose on the ground: on uneven ground that moves away from under them. What is left
     * hangs on the rock that stays, so nothing floats wherever the prefab stands.
     */
    private void dropLoose() {
        boolean[] held = new boolean[cells.length];
        IntArrayList open = new IntArrayList();
        for (int c = 0; c < tops.length; c++) {
            if (loose[c] >= 0) continue;
            for (int y = ground; y < end[c]; y++) {
                held[c * height + y] = true;
                if (!plant(states[0][cells[c * height + y]])) open.add(c * height + y);
            }
        }
        while (!open.isEmpty()) {
            int at = open.popInt(), c = at / height, y = at % height, x = c / length, z = c % length;
            if (y > 0) hold(held, open, c, y - 1);
            if (y < height - 1) hold(held, open, c, y + 1);
            if (x > 0) hold(held, open, c - length, y);
            if (x < width - 1) hold(held, open, c + length, y);
            if (z > 0) hold(held, open, c - 1, y);
            if (z < length - 1) hold(held, open, c + 1, y);
        }
        for (int c = 0; c < tops.length; c++) {
            for (int y = end[c]; y < tops[c]; y++) {
                if (!held[c * height + y]) cells[c * height + y] = 0;
            }
            // icicles whose rock went, and snow that lay on it
            for (int y = height - 2; y > ground; y--) {
                if (isIcicle(states[0][cells[c * height + y]]) && states[0][cells[c * height + y + 1]] == null) cells[c * height + y] = 0;
            }
            for (int y = ground + 1; y < height; y++) {
                BlockState s = states[0][cells[c * height + y]], under = states[0][cells[c * height + y - 1]];
                if (s != null && s.getBlock() instanceof SnowLayerBlock && (under == null || plant(under))) cells[c * height + y] = 0;
            }
        }
    }

    private void hold(boolean[] held, IntArrayList open, int c, int y) {
        int at = c * height + y;
        if (held[at] || y < end[c] || states[0][cells[at]] == null) return;
        held[at] = true;
        // a plant holds nothing
        if (!plant(states[0][cells[at]])) open.add(at);
    }

    /** The state a schematic names. Where Terra's blocks are not registered (unit tests) the game's nearest stone stands in for them. */
    static BlockState state(String text) {
        if (text.equals("minecraft:grass")) text = "minecraft:short_grass"; // its name since 1.20.3; the pictures keep the old one
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, text, false).blockState();
        } catch (CommandSyntaxException e) {
            if (!text.startsWith("ashfall_terrain:")) throw new IllegalStateException("A prefab names a block that does not exist: " + text, e);
            if (text.contains("tuft")) return Blocks.DEAD_BUSH.defaultBlockState();
            if (!text.contains("rock")) return Blocks.STONE.defaultBlockState();
            try {
                String stone = text.startsWith("ashfall_terrain:pale") ? "minecraft:sandstone" : "minecraft:red_sandstone";
                return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, text.replaceFirst("ashfall_terrain:\\w*?rock(?=_|\\[|$)", stone), false).blockState();
            } catch (CommandSyntaxException again) {
                throw new IllegalStateException("A prefab names a block that does not exist: " + text, again);
            }
        }
    }

    /** @param name path under {@code data/ashfall_terrain/prefabs} without the ending */
    static TerraPrefab load(String name) {
        try (InputStream in = TerraPrefab.class.getResourceAsStream("/data/ashfall_terrain/prefabs/" + name + ".schem")) {
            if (in == null) throw new IllegalStateException("Prefab " + name + " is missing");
            return read(name, NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap()));
        } catch (IOException e) {
            throw new UncheckedIOException("Prefab " + name + " cannot be read", e);
        }
    }

    @Override
    public TerraPrefab get() {
        return this;
    }

    @Override
    public int reach() {
        return Math.max(width, length) / 2 + 1;
    }

    /** The column at this distance from the middle of the prefab as it is set, or -1. */
    private int columnAt(int turn, int dx, int dz) {
        int x = dx, z = dz;
        for (int i = turn & 3; i > 0; i--) { // back: a turn clockwise takes (x, z) to (-z, x)
            int t = x;
            x = z;
            z = -t;
        }
        if (turn >= 4) x = -x;
        x += width / 2;
        z += length / 2;
        return x < 0 || z < 0 || x >= width || z >= length ? -1 : x * length + z;
    }

    /** True if the prefab has any block over the ground in this column. */
    boolean covers(int turn, int dx, int dz) {
        int c = columnAt(turn, dx, dz);
        return c >= 0 && tops[c] > ground;
    }

    /**
     * Writes one column into {@code out}, where {@code out[0]} is the world's ground block and {@code out[1]} the block over it. What is there already stays, plants aside.
     *
     * @param base height of the ground the prefab was set for, {@code surface} height of the ground of this column
     */
    void column(int turn, int dx, int dz, int base, int surface, BlockState[] out) {
        int c = columnAt(turn, dx, dz);
        if (c < 0 || tops[c] == 0) return;
        BlockState[] turned = states[turn];
        int start = c * height, up = ground - 1 + surface - base; // the layer that is at the height of the ground here
        // the rock stays where it is, whatever the ground does: it comes out of a slope, and where the ground falls away more of it shows
        for (int i = 0; i < Math.min(-up, out.length); i++) put(out, i, turned[cells[start]]); // under its lowest layer it goes on down
        for (int y = Math.max(0, up); y < tops[c] && y - up < out.length; y++) if (loose[c] < 0 || y < loose[c] || y >= end[c]) put(out, y - up, turned[cells[start + y]]);
        if (loose[c] < 0 || root[c] - 1 > up) return; // nothing lies here, or the rock below it comes out of the ground
        for (int y = Math.max(0, ground - 1); y < end[c] && y - ground + 1 < out.length; y++) if (y >= loose[c]) put(out, y - ground + 1, turned[cells[start + y]]);
    }

    private static void put(BlockState[] out, int i, BlockState state) {
        if (state != null && (out[i] == null || plant(out[i]) && !plant(state))) out[i] = state;
    }

    private static boolean isIcicle(BlockState state) {
        return state != null && state.getBlock() instanceof HangingIceBlock;
    }

    /** Dry grass, dead bushes and dead coral, layers of snow and icicles: they give way to rock and hold nothing. */
    static boolean plant(BlockState state) {
        return state != null && (state.getBlock() instanceof VegetationBlock || state.getBlock() instanceof BaseCoralPlantTypeBlock
                || state.getBlock() instanceof SnowLayerBlock || state.getBlock() instanceof HangingIceBlock);
    }

    @Override
    public String toString() {
        return name + " " + width + "x" + height + "x" + length + " " + Arrays.hashCode(tops);
    }
}
