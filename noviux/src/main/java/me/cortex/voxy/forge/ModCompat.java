package me.cortex.voxy.forge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.cortex.voxy.common.Logger;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.loading.FMLPaths;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Compatibility layer between modded blocks and the LOD model bakery (client only, purely cosmetic).
 *
 * The bakery only has a block state, no world, no ModelData, no block entity. Many modded blocks cannot be drawn like that (connected models, machines that are only drawn
 * by a block entity renderer, thin branches ...). For those the state is replaced by something that looks right at distance, in this order:
 *  1. rules from config/noviux-lod-compat.json (per block id, "mod:<namespace>", "#tag" or "prefix*"): remap / air / full_cube / default
 *  2. built-in handlers (Dynamic Trees branches and rooty soil, soft dependency by reflection, only active when the mod is loaded)
 *  3. automatic fallback inside the bakery (SoftwareModelTextureBakery): a model with no quads, or that covers (almost) nothing, of a block with a (nearly) full shape
 *     is baked as a cube textured with the model's particle sprite.
 * All decisions are logged once and summarised (see {@link #summaryIfChanged()}).
 */
public final class ModCompat {
    private ModCompat() {}

    public enum Action {DEFAULT, AIR, FULL_CUBE, REMAP}

    private static final class Rule {
        String match;
        String action = "default";
        String remap;
        transient Action parsedAction;
        transient BlockState remapState;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Set<String> LOGGED = ConcurrentHashMap.newKeySet();

    // ---- settings (file, overridable with system properties) ----
    private static volatile boolean dtEnabled = true;
    /** "pillar" (default): every branch is a thin vertical pillar 2*radius pixels wide, like Dynamic Trees; "log": old look (air below trunkMinRadius, full log above); "air": thin branches dropped */
    private static volatile String dtThin = System.getProperty("noviux.dt.thin", "pillar");
    private static volatile int dtTrunkRadius = Integer.getInteger("noviux.dt.trunkRadius", 3);
    private static volatile boolean autoFallback = true;
    private static volatile float minCoverage = 0.015f;
    private static volatile List<Rule> rules = new ArrayList<>();
    private static volatile boolean loaded;

    // ---- statistics (written by the model baking thread, read by the render thread) ----
    private static final AtomicInteger baked = new AtomicInteger(), remapped = new AtomicInteger(), airRule = new AtomicInteger(), cubeRule = new AtomicInteger(),
            autoCube = new AtomicInteger(), autoAir = new AtomicInteger(), emptyModels = new AtomicInteger();
    private static final List<String> FIRST = new CopyOnWriteArrayList<>();
    private static int lastSummaryTotal = -1;
    private static final Set<BlockState> FORCED_CUBE = ConcurrentHashMap.newKeySet();

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("noviux-lod-compat.json");
    }

    /** (re)reads config/noviux-lod-compat.json, creating it with the defaults if missing. Models that are already baked keep their look until the next game start. */
    public static synchronized void reloadRules() {
        loaded = true;
        try {
            Path f = file();
            if (!Files.exists(f)) {
                Files.writeString(f, DEFAULTS, StandardCharsets.UTF_8);
                Logger.info("noviux compat: created " + f);
            }
            JsonObject root = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("dynamicTrees")) {
                var dt = root.getAsJsonObject("dynamicTrees");
                if (dt.has("enabled")) dtEnabled = dt.get("enabled").getAsBoolean();
                //"branchShape" replaces the old "thinBranches" key (old config files say "air", which is what dropped the thin tree tops)
                if (dt.has("branchShape") && System.getProperty("noviux.dt.thin") == null) dtThin = dt.get("branchShape").getAsString();
                if (dt.has("trunkMinRadius") && System.getProperty("noviux.dt.trunkRadius") == null) dtTrunkRadius = dt.get("trunkMinRadius").getAsInt();
            }
            if (root.has("autoFallback")) {
                var af = root.getAsJsonObject("autoFallback");
                if (af.has("enabled")) autoFallback = af.get("enabled").getAsBoolean();
                if (af.has("minCoverage")) minCoverage = af.get("minCoverage").getAsFloat();
            }
            var list = new ArrayList<Rule>();
            if (root.has("rules")) {
                for (var e : root.getAsJsonArray("rules")) {
                    Rule r = GSON.fromJson(e, Rule.class);
                    if (r == null || r.match == null) continue;
                    String a = r.action == null ? "default" : r.action.toLowerCase();
                    r.parsedAction = switch (a) {
                        case "air" -> Action.AIR;
                        case "full_cube" -> Action.FULL_CUBE;
                        case "remap" -> Action.REMAP;
                        default -> Action.DEFAULT;
                    };
                    if (r.parsedAction == Action.REMAP) {
                        try {
                            r.remapState = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), r.remap, false).blockState();
                        } catch (Throwable t) {
                            Logger.warn("noviux compat: rule " + r.match + " has an invalid remap '" + r.remap + "', ignored");
                            continue;
                        }
                    }
                    list.add(r);
                }
            }
            rules = list;
            Logger.info("noviux compat: " + list.size() + " rules loaded, dynamicTrees=" + dtEnabled + " (branch shape: " + dtThin + ", trunk radius >= " + dtTrunkRadius
                    + "), autoFallback=" + autoFallback + " minCoverage=" + minCoverage);
        } catch (Throwable t) {
            Logger.error("noviux compat: could not read the rules file, using the defaults", t);
        }
    }

    private static final String DEFAULTS = """
            {
              "_comment": "Noviux LOD compatibility. rules: first match wins. match = 'namespace:block', 'mod:namespace', '#namespace:tag' or 'namespace:prefix*'. action = default | air | full_cube (cube with the model's particle texture) | remap (needs \\"remap\\": \\"namespace:block[prop=value]\\").",
              "dynamicTrees": { "enabled": true, "branchShape": "pillar", "trunkMinRadius": 3 },
              "autoFallback": { "enabled": true, "minCoverage": 0.015 },
              "rules": []
            }
            """;

    private static boolean matches(Rule r, BlockState state, ResourceLocation id) {
        String m = r.match;
        if (m.startsWith("mod:")) return id.getNamespace().equals(m.substring(4));
        if (m.startsWith("#")) {
            var rl = ResourceLocation.tryParse(m.substring(1));
            return rl != null && state.is(TagKey.create(Registries.BLOCK, rl));
        }
        if (m.endsWith("*")) return id.toString().startsWith(m.substring(0, m.length() - 1));
        return id.toString().equals(m);
    }

    // ---- Dynamic Trees (reflection) ----
    private static boolean dtInit, dtPresent;
    private static Class<?> branchClass, rootyClass;
    private static Method branchGetPrimitiveLog, branchGetRadius, rootyGetPrimitiveSoilState;

    private static synchronized void initDt() {
        if (dtInit) return;
        try {
            if (!net.minecraftforge.fml.ModList.get().isLoaded("dynamictrees")) {
                dtInit = true;
                return;
            }
            branchClass = Class.forName("com.ferreusveritas.dynamictrees.block.branch.BranchBlock");
            rootyClass = Class.forName("com.ferreusveritas.dynamictrees.block.rooty.RootyBlock");
            branchGetPrimitiveLog = branchClass.getMethod("getPrimitiveLog");
            branchGetRadius = branchClass.getMethod("getRadius", BlockState.class);
            rootyGetPrimitiveSoilState = rootyClass.getMethod("getPrimitiveSoilState", BlockState.class);
            dtPresent = true;
            Logger.info("noviux compat: Dynamic Trees found");
        } catch (Throwable t) {
            Logger.error("noviux compat: Dynamic Trees detected but its API could not be bound, no compat for it", t);
        } finally {
            dtInit = true;
        }
    }

    private static BlockState dynamicTrees(BlockState state) {
        if (!dtEnabled) return null;
        if (!dtInit) initDt();
        if (!dtPresent) return null;
        try {
            Block b = state.getBlock();
            if (branchClass.isInstance(b)) {
                int radius = (int) branchGetRadius.invoke(b, state);
                boolean pillar = "pillar".equals(dtThin);
                if (!pillar && radius < dtTrunkRadius && !"log".equals(dtThin)) {
                    note(state, "dt branch radius " + radius, Action.AIR, remapped);
                    return Blocks.AIR.defaultBlockState();
                }
                @SuppressWarnings("unchecked")
                Optional<Block> log = (Optional<Block>) branchGetPrimitiveLog.invoke(b);
                if (log.isPresent()) {
                    BlockState out = log.get().defaultBlockState();
                    if (out.hasProperty(RotatedPillarBlock.AXIS)) out = out.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
                    if (pillar && radius >= 1 && radius < 8) PILLAR_PX.put(state, Math.max(2, radius * 2));
                    note(state, "dt branch radius " + radius + " -> " + id(log.get()) + (pillar ? " (pillar " + Math.max(2, radius * 2) + "px)" : ""), Action.REMAP, remapped);
                    return out;
                }
                note(state, "dt branch without primitive log", Action.AIR, remapped);
                return Blocks.AIR.defaultBlockState();
            }
            if (rootyClass.isInstance(b)) {
                BlockState soil = (BlockState) rootyGetPrimitiveSoilState.invoke(b, state);
                if (soil != null) {
                    note(state, "dt rooty soil -> " + id(soil.getBlock()), Action.REMAP, remapped);
                    return soil;
                }
            }
        } catch (Throwable t) {
            if (LOGGED.add("dt-fail")) Logger.error("noviux compat: Dynamic Trees compat failed, disabling it", t);
            dtPresent = false;
        }
        return null;
    }

    private static ResourceLocation id(Block b) {
        return BuiltInRegistries.BLOCK.getKey(b);
    }

    private static void note(BlockState state, String why, Action what, AtomicInteger counter) {
        counter.incrementAndGet();
        String key = id(state.getBlock()) + "/" + what;
        if (LOGGED.add(key)) {
            String line = id(state.getBlock()) + ": " + why + " (" + what + ")";
            if (FIRST.size() < 50) FIRST.add(line);
            Logger.info("noviux compat: " + line);
        }
    }

    /**
     * Returns the state that should be baked instead of the given one (the same state if nothing applies). A rule "full_cube" is recorded and answered by
     * {@link #forcedFullCube(BlockState)}; "air" returns the air state.
     */
    public static BlockState mapForBake(BlockState state) {
        if (!loaded) reloadRules();
        baked.incrementAndGet();
        try {
            ResourceLocation id = id(state.getBlock());
            for (Rule r : rules) {
                if (!matches(r, state, id)) continue;
                switch (r.parsedAction) {
                    case AIR -> {
                        note(state, "rule '" + r.match + "'", Action.AIR, airRule);
                        return Blocks.AIR.defaultBlockState();
                    }
                    case FULL_CUBE -> {
                        note(state, "rule '" + r.match + "'", Action.FULL_CUBE, cubeRule);
                        FORCED_CUBE.add(state);
                        return state;
                    }
                    case REMAP -> {
                        note(state, "rule '" + r.match + "' -> " + r.remap, Action.REMAP, remapped);
                        return r.remapState;
                    }
                    default -> {
                        return state;//explicit "default": no handler, no remap (the automatic fallback still applies)
                    }
                }
            }
            var dt = dynamicTrees(state);
            if (dt != null) return dt;
        } catch (Throwable t) {
            if (LOGGED.add("map-fail")) Logger.error("noviux compat: mapForBake failed", t);
        }
        return state;
    }

    private static final java.util.Map<BlockState, Integer> PILLAR_PX = new ConcurrentHashMap<>();

    /** width in pixels (2..14) of the thin vertical pillar to bake for this ORIGINAL (unmapped) state, 0 = bake normally. Valid after {@link #mapForBake}. */
    public static int pillarPixels(BlockState original) {
        Integer v = PILLAR_PX.get(original);
        return v == null ? 0 : v;
    }

    public static boolean forcedFullCube(BlockState state) {
        return FORCED_CUBE.contains(state);
    }

    public static boolean autoFallbackEnabled() {
        return autoFallback;
    }

    public static float minCoverage() {
        return minCoverage;
    }

    /** true if the block's collision/visual shape fills (nearly) the whole block, so a cube is a reasonable stand-in */
    public static boolean nearlyFullShape(BlockState state) {
        try {
            var shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            if (shape.isEmpty()) return false;
            var bb = shape.bounds();
            return bb.getXsize() >= 0.75 && bb.getYsize() >= 0.75 && bb.getZsize() >= 0.75;
        } catch (Throwable t) {
            return false;
        }
    }

    /** called by the bakery when the model without world data was empty or nearly empty and a stand-in cube was baked instead */
    public static void reportAutoCube(BlockState state, int quads, float coverage) {
        note(state, String.format("model has %d quads, coverage %.1f%%, no world data", quads, coverage * 100), Action.FULL_CUBE, autoCube);
    }

    /** the model is empty and there is nothing to stand in for it (block with a small/no shape, usually drawn by a block entity renderer only) */
    public static void reportEmptyModel(BlockState state) {
        emptyModels.incrementAndGet();
        if (LOGGED.add("empty:" + id(state.getBlock()))) {
            String line = id(state.getBlock()) + ": baked LOD model has no quads and no usable shape (invisible in the LOD)";
            if (FIRST.size() < 50) FIRST.add(line);
            Logger.info("noviux compat: " + line + ", state " + state);
        }
    }

    public static String summary() {
        return "noviux compat summary: block states baked=" + baked.get() + " remapped=" + remapped.get() + " rule-air=" + airRule.get() + " rule-cube=" + cubeRule.get()
                + " auto-cube-fallback=" + autoCube.get() + " empty-model=" + emptyModels.get() + (FIRST.isEmpty() ? "" : " | first entries: " + String.join("; ", FIRST));
    }

    /** logs the summary when it changed since the last call (called from the render thread now and then) */
    public static void summaryIfChanged() {
        int total = baked.get() + remapped.get() + autoCube.get() + emptyModels.get() + airRule.get() + cubeRule.get();
        if (total == lastSummaryTotal) return;
        lastSummaryTotal = total;
        Logger.info(summary());
    }

    public static List<String> firstEntries() {
        return Collections.unmodifiableList(FIRST);
    }
}
