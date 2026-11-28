package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where boulders may stand and what a Dynamic Trees root may really be standing on. One rule for every pass, because the old per-pass checks
 * (a grass block under the spot, flat ground within 3 blocks, no snow nearby) all pass on the flat ledge at the top of a cliff and on a grassy
 * summit, and a tree that Dynamic Trees grew on bare rock passed the tree guard because its root block comes from the {@code dynamictrees}
 * namespace, whatever it imitates.
 */
final class NovigenSiteRules {
    /** boulders only on the low ground (foothills and lowland), never on the high mountain */
    static final int BOULDER_MAX_ABOVE_SEA = 50;
    /** the soil check under a root only applies this high: lowland roots on a thin soil are fine */
    private static final int THIN_SOIL_ABOVE_SEA = 45;

    private NovigenSiteRules() {}

    /**
     * True when the ground drops or rises sharply around the spot: a cliff edge, a ledge on a cliff face, a summit or a steep slope. Looks 4 and 9
     * blocks out in the 8 directions, so the flat top of a cliff (flat within 3 blocks, a drop at 5) counts as a cliff.
     */
    static boolean cliffy(WorldGenLevel level, int x, int y, int z) {
        for (int r : new int[]{4, 9}) {
            int limit = r == 4 ? 3 : 5;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    int h = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x + dx * r, z + dz * r);
                    if (Math.abs(h - y) > limit) return true;
                }
            }
        }
        return false;
    }

    /** a boulder (or rock outcrop) may stand here: low ground, not near any cliff, ledge, summit or steep slope */
    static boolean boulderSiteOk(WorldGenLevel level, int x, int y, int z, int seaLevel) {
        return y <= seaLevel + BOULDER_MAX_ABOVE_SEA && !cliffy(level, x, y, z);
    }

    // ---- Dynamic Trees roots ----------------------------------------------------------------------------------------------------------

    private static final String[] ROCK_WORDS = {"stone", "rock", "gravel", "deepslate", "andesite", "granite", "diorite", "tuff", "basalt", "blackstone",
            "calcite", "dripstone", "slate", "marble", "schist", "gneiss", "phyllite", "quartzite", "dolomite", "chert", "shale", "chalk", "conglomerate",
            "rhyolite", "dacite", "gabbro", "snow", "ice"};

    private static final ConcurrentHashMap<Class<?>, Method[]> PRIMITIVE = new ConcurrentHashMap<>();

    /** true for a Dynamic Trees root block (or any rooty block) */
    static boolean isRoot(BlockState s) {
        var key = ForgeRegistries.BLOCKS.getKey(s.getBlock());
        return key != null && (key.getNamespace().startsWith("dynamictrees") || key.getPath().contains("root"));
    }

    /**
     * True when the root block at {@code rootPos} stands on rock: its name says it imitates stone (rooty stone, gravel ...), the soil block its
     * mod says it is made of is not soil, or, on the high ground, the block under it is not soil either (a root on a skin of dirt over rock).
     */
    static boolean rootOnRock(WorldGenLevel level, BlockState root, BlockPos rootPos, int seaLevel) {
        var key = ForgeRegistries.BLOCKS.getKey(root.getBlock());
        if (key != null) {
            String path = key.getPath().toLowerCase(Locale.ROOT);
            if (path.contains("root")) path = path.replace("rooty", "").replace("roots", "");
            for (String w : ROCK_WORDS) {
                if (path.contains(w)) return true;
            }
        }
        BlockState primitive = primitiveSoil(root);
        if (primitive != null && !primitive.isAir() && !primitive.is(Blocks.WATER) && !isGoodSoil(primitive)) return true;
        if (rootPos.getY() > seaLevel + THIN_SOIL_ABOVE_SEA) {
            BlockState below = level.getBlockState(rootPos.below());
            if (!isGoodSoil(below) && !isSubsoil(below)) return true;
        }
        return false;
    }

    private static boolean isGoodSoil(BlockState s) {
        if (s.is(Blocks.MANGROVE_ROOTS) || s.is(Blocks.MUDDY_MANGROVE_ROOTS)) return true;
        return NovigenTrees.isSoilBelow(s) && !isRoot(s);
    }

    /** what lies under real soil: sand's sandstone, the badlands' terracotta, clay, the mangroves' mud */
    private static boolean isSubsoil(BlockState s) {
        if (s.is(BlockTags.TERRACOTTA) || s.is(Blocks.CLAY) || s.is(BlockTags.SAND) || s.is(Blocks.MUD) || s.is(Blocks.PACKED_MUD)) return true;
        var key = ForgeRegistries.BLOCKS.getKey(s.getBlock());
        return key != null && key.getPath().contains("sandstone");
    }

    /**
     * The soil block a Dynamic Trees root is made of, read through the mod's own accessor ({@code getPrimitiveSoilBlock} /
     * {@code getPrimitiveSoilState}, also through {@code getSoilProperties()}); null when the mod has no such accessor (the name and the block
     * under the root decide then).
     */
    private static BlockState primitiveSoil(BlockState root) {
        try {
            Block block = root.getBlock();
            Method[] ms = PRIMITIVE.computeIfAbsent(block.getClass(), NovigenSiteRules::findAccessors);
            for (Method m : ms) {
                Object target = m.getDeclaringClass().isInstance(block) ? block : null;
                if (target == null) continue;
                Object r = m.getParameterCount() == 0 ? m.invoke(block) : m.invoke(block, root);
                if (r instanceof BlockState bs) return bs;
                if (r instanceof Block b) return b.defaultBlockState();
            }
        } catch (Throwable ignored) {
            // not the API assumed: fall back to the name and the block under the root
        }
        return null;
    }

    private static Method[] findAccessors(Class<?> cls) {
        java.util.ArrayList<Method> out = new java.util.ArrayList<>();
        for (Method m : cls.getMethods()) {
            String n = m.getName();
            if (!n.equals("getPrimitiveSoilBlock") && !n.equals("getPrimitiveSoilState")) continue;
            Class<?> rt = m.getReturnType();
            if (!BlockState.class.isAssignableFrom(rt) && !Block.class.isAssignableFrom(rt)) continue;
            int pc = m.getParameterCount();
            if (pc == 0 || (pc == 1 && m.getParameterTypes()[0] == BlockState.class)) out.add(m);
        }
        return out.toArray(new Method[0]);
    }
}
