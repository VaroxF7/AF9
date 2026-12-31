package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.core.registries.BuiltInRegistries;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a Dynamic Trees root may really be standing on: a tree that Dynamic Trees grew on bare rock passed the old tree guard because its root
 * block comes from the {@code dynamictrees} namespace, whatever it imitates.
 */
final class TerraSiteRules {
    /** the soil check under a root only applies this high: lowland roots on a thin soil are fine */
    private static final int THIN_SOIL_ABOVE_SEA = 45;

    private TerraSiteRules() {}

    // ---- Dynamic Trees roots ----------------------------------------------------------------------------------------------------------

    private static final String[] ROCK_WORDS = {"stone", "rock", "gravel", "deepslate", "andesite", "granite", "diorite", "tuff", "basalt", "blackstone",
            "calcite", "dripstone", "slate", "marble", "schist", "gneiss", "phyllite", "quartzite", "dolomite", "chert", "shale", "chalk", "conglomerate",
            "rhyolite", "dacite", "gabbro", "snow", "ice"};

    private static final ConcurrentHashMap<Class<?>, Method[]> PRIMITIVE = new ConcurrentHashMap<>();

    /** true for a Dynamic Trees root block (or any rooty block) */
    static boolean isRoot(BlockState s) {
        var key = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        return key != null && (key.getNamespace().startsWith("dynamictrees") || key.getPath().contains("root"));
    }

    /**
     * True when the root block at {@code rootPos} stands on rock: its name says it imitates stone (rooty stone, gravel ...), the soil block its
     * mod says it is made of is not soil, or, on the high ground, the block under it is not soil either (a root on a skin of dirt over rock).
     */
    static boolean rootOnRock(WorldGenLevel level, BlockState root, BlockPos rootPos, int seaLevel) {
        var key = BuiltInRegistries.BLOCK.getKey(root.getBlock());
        // the mangroves' root block sits above the ground on its own roots, and Dynamic Trees names a log as what it is made of
        if (key != null && key.getPath().contains("aerial_roots")) return false;
        if (key != null) {
            String path = key.getPath().toLowerCase(Locale.ROOT);
            if (path.contains("root")) path = path.replace("rooty", "").replace("roots", "");
            for (String w : ROCK_WORDS) {
                if (path.contains(w)) return true;
            }
        }
        BlockState primitive = primitiveSoil(root);
        if (primitive != null && !primitive.isAir() && !primitive.is(Blocks.WATER) && !isGoodSoil(primitive)
                && !isNaturalSoil(primitive)) return true;
        if (rootPos.getY() > seaLevel + THIN_SOIL_ABOVE_SEA) {
            BlockState below = level.getBlockState(rootPos.below());
            if (!isGoodSoil(below) && !isSubsoil(below)) return true;
        }
        return false;
    }

    private static boolean isGoodSoil(BlockState s) {
        if (s.is(Blocks.MANGROVE_ROOTS) || s.is(Blocks.MUDDY_MANGROVE_ROOTS)) return true;
        return TerraTrees.isSoilBelow(s) && !isRoot(s);
    }

    /** soils Dynamic Trees grows on that are not in the dirt or sand tags */
    private static boolean isNaturalSoil(BlockState s) {
        return s.is(Blocks.CLAY) || s.is(BlockTags.TERRACOTTA) || s.is(Blocks.PACKED_MUD);
    }

    /** what lies under real soil: sand's sandstone, the Highland Savanna's terracotta, clay, the mangroves' mud */
    private static boolean isSubsoil(BlockState s) {
        if (s.is(BlockTags.TERRACOTTA) || s.is(Blocks.CLAY) || s.is(BlockTags.SAND) || s.is(Blocks.MUD) || s.is(Blocks.PACKED_MUD)) return true;
        var key = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        return key != null && key.getPath().contains("sandstone");
    }

    /**
     * The soil block a Dynamic Trees root is made of, read through the mod's own accessor ({@code getPrimitiveSoilBlock} /
     * {@code getPrimitiveSoilState}, also through {@code getSoilProperties()}); null when the mod has no such accessor (the name and the block
     * under the root decide then).
     */
    static BlockState primitiveSoil(BlockState root) {
        try {
            Block block = root.getBlock();
            Method[] ms = PRIMITIVE.computeIfAbsent(block.getClass(), TerraSiteRules::findAccessors);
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
