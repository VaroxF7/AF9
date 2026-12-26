package novigen.worldgen;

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
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.block.BaseCoralPlantTypeBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

import novigen.block.HangingIceBlock;

/**
 * A piece of landscape made by hand or by a tool and placed by the world generator, like Hytale's prefabs. It is read from a Sponge schematic (.schem, what WorldEdit
 * saves) in {@code data/novigen/prefabs}, so any build can be dropped in: the schematic's offset says how many of its layers lie in the ground.
 *
 * <p>Read once and never changed, so all threads may use it. A prefab is asked for single columns ({@link #column}), which makes it the same whichever chunk is generated
 * first, and lets Noviux SeedGen build it too.</p>
 */
final class NovigenPrefab {

    /** Ways to set a prefab: four turns, each also mirrored. */
    static final int TURNS = 8;

    /** Rock up to this high over the ground follows the ground up and down (the foot of a rock), rock from {@link #stiff} on stays where it is. */
    private static final int SOFT = 3, MOST_STIFF = 18;

    final String name;
    final int width, height, length;
    /** the first layer above the ground */
    final int ground;
    /** [turn][palette index] */
    private final BlockState[][] states;
    /** [palette index], as read */
    private final BlockState[] plain;
    /** the same rock in the stone and under the snow or ice of other countries, by look, made when it is first set there; given back when memory runs short */
    private final AtomicReferenceArray<SoftReference<NovigenPrefab>> dressed = new AtomicReferenceArray<>(NovigenRockLook.values().length);
    /** the palette index of each block, column after column, from the lowest layer up */
    private final short[] cells;
    /** of each column: the height above the ground of the rock that stands on the ground without a gap, or -1 */
    private final short[] foot;
    /** how high a column's foot has to be to stay where it is on uneven ground */
    private final int stiff;
    /** of each column: the layer over its highest block, 0 if it is empty */
    private final short[] tops;

    /** @param cells the palette index of each block, column after column ({@code x * length + z}), from the lowest layer up */
    private NovigenPrefab(String name, int width, int height, int length, int ground, BlockState[] plain, short[] cells) {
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
        foot = new short[width * length];
        tops = new short[width * length];
        for (int c = 0; c < foot.length; c++) {
            for (int y = height; y > 0 && tops[c] == 0; y--) if (states[0][cells[c * height + y - 1]] != null) tops[c] = (short) y;
            int y = ground;
            while (y < height && states[0][cells[c * height + y]] != null && !plant(states[0][cells[c * height + y]])) y++;
            while (y < height && plant(states[0][cells[c * height + y]])) y++; // rock over a plant is an overhang, not part of the foot
            foot[c] = (short) (y == ground ? -1 : y - ground);
        }
        int most = 0;
        for (short f : foot) most = Math.max(most, f);
        stiff = Math.max(SOFT + 1, Math.min(MOST_STIFF, Math.round(most * 0.6f)));
        dropLoose();
    }

    private static NovigenPrefab read(String name, CompoundTag tag) {
        int width = tag.getShort("Width") & 0xFFFF, height = tag.getShort("Height") & 0xFFFF, length = tag.getShort("Length") & 0xFFFF;
        int[] offset = tag.getIntArray("Offset");
        int ground = offset.length == 3 ? Math.max(0, Math.min(height, -offset[1])) : 0;
        CompoundTag palette = tag.getCompound("Palette");
        BlockState[] plain = new BlockState[palette.getAllKeys().stream().mapToInt(palette::getInt).max().orElse(0) + 1];
        for (String key : palette.getAllKeys()) plain[palette.getInt(key)] = state(key);
        if (plain[0] != null && !plain[0].isAir()) throw new IllegalStateException("Prefab " + name + ": the first entry of the palette must be air");
        short[] cells = new short[width * length * height];
        byte[] data = tag.getByteArray("BlockData");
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
        return new NovigenPrefab(name, width, height, length, ground, plain, cells);
    }

    /** This rock as it is in another country. */
    NovigenPrefab in(NovigenRockLook look) {
        if (look == NovigenRockLook.PLAIN) return this;
        SoftReference<NovigenPrefab> kept = dressed.get(look.ordinal());
        NovigenPrefab made = kept == null ? null : kept.get();
        if (made == null) { // two threads may both make it: the same rock
            BlockState[] stones = Arrays.stream(plain).map(look::dress).toArray(BlockState[]::new);
            NovigenRockCover cover = new NovigenRockCover(width, height, length, ground, stones, cells);
            cover.lay(look.cover);
            made = new NovigenPrefab(name + " " + look, width, cover.height, length, ground, cover.palette(), cover.cells);
            dressed.set(look.ordinal(), new SoftReference<>(made));
        }
        return made;
    }

    /**
     * Takes away overhanging blocks that are joined to the rest only by columns that follow the ground: on uneven ground those move away from under them. What is left
     * hangs on columns that stay, so no rock floats wherever the prefab stands.
     */
    private void dropLoose() {
        boolean[] held = new boolean[cells.length];
        IntArrayList open = new IntArrayList();
        for (int c = 0; c < foot.length; c++) {
            if (foot[c] < stiff) continue;
            for (int y = ground; y < ground + foot[c]; y++) {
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
        for (int c = 0; c < foot.length; c++) {
            for (int y = ground + Math.max(0, foot[c]); y < tops[c]; y++) {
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
        if (held[at] || y < ground + Math.max(0, foot[c]) || states[0][cells[at]] == null) return;
        held[at] = true;
        // a plant holds nothing
        if (!plant(states[0][cells[at]])) open.add(at);
    }

    /** The state a schematic names. Where Novigen's blocks are not registered (unit tests) the game's nearest stone stands in for them. */
    private static BlockState state(String text) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), text, false).blockState();
        } catch (CommandSyntaxException e) {
            if (!text.startsWith("novigen:")) throw new IllegalStateException("A prefab names a block that does not exist: " + text, e);
            if (text.contains("tuft")) return Blocks.DEAD_BUSH.defaultBlockState();
            if (!text.contains("rock")) return Blocks.STONE.defaultBlockState();
            try {
                String stone = text.startsWith("novigen:pale") ? "minecraft:sandstone" : "minecraft:red_sandstone";
                return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), text.replaceFirst("novigen:\\w*?rock(?=_|\\[|$)", stone), false).blockState();
            } catch (CommandSyntaxException again) {
                throw new IllegalStateException("A prefab names a block that does not exist: " + text, again);
            }
        }
    }

    /** @param name path under {@code data/novigen/prefabs} without the ending */
    static NovigenPrefab load(String name) {
        try (InputStream in = NovigenPrefab.class.getResourceAsStream("/data/novigen/prefabs/" + name + ".schem")) {
            if (in == null) throw new IllegalStateException("Prefab " + name + " is missing");
            return read(name, NbtIo.readCompressed(in));
        } catch (IOException e) {
            throw new UncheckedIOException("Prefab " + name + " cannot be read", e);
        }
    }

    /** No block of the prefab lies farther than this from its middle, along x or z, however it is turned. */
    int reach() {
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
        int start = c * height, lift = 0, standing = ground + Math.max(0, foot[c]);
        if (foot[c] > 0) {
            // the foot of the rock follows the ground, so its sand steps neither hang over a dip nor drown in a rise
            float t = Math.max(0.0f, Math.min(1.0f, (stiff - foot[c]) / (float) (stiff - SOFT)));
            lift = Math.round((surface - base) * t);
            if (foot[c] + lift + base <= surface) standing = 0; // under the ground
        } else {
            standing = 0; // only an overhang: the ground under it is left alone
        }
        if (standing > 0) {
            for (int i = 0; ; i++) {
                int y = surface + i - base - lift + ground - 1;
                if (y >= standing || i >= out.length) break;
                put(out, i, turned[cells[start + Math.max(0, y)]]); // under its lowest layer the rock goes on down to the ground
            }
        }
        for (int y = ground + Math.max(0, foot[c]); y < tops[c]; y++) {
            int i = y - ground + 1 + base - surface;
            if (i > 0 && i < out.length) put(out, i, turned[cells[start + y]]);
        }
    }

    private static void put(BlockState[] out, int i, BlockState state) {
        if (state != null && (out[i] == null || plant(out[i]) && !plant(state))) out[i] = state;
    }

    private static boolean isIcicle(BlockState state) {
        return state != null && state.getBlock() instanceof HangingIceBlock;
    }

    /** Dry grass, dead bushes and dead coral, layers of snow and icicles: they give way to rock and hold nothing. */
    static boolean plant(BlockState state) {
        return state != null && (state.getBlock() instanceof BushBlock || state.getBlock() instanceof BaseCoralPlantTypeBlock
                || state.getBlock() instanceof SnowLayerBlock || state.getBlock() instanceof HangingIceBlock);
    }

    @Override
    public String toString() {
        return name + " " + width + "x" + height + "x" + length + " " + Arrays.hashCode(tops);
    }
}
