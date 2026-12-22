package me.cortex.voxy.seedgen.compat;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import me.cortex.voxy.common.util.UnsafeUtil;
import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.common.world.ModifiableBiomeInfo;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.server.ServerLifecycleHooks;

/**
 * Dynamic Trees reads which trees grow where, their codes and how each of them grows when a server loads its data packs, and looks the biomes up in that server. A player
 * on somebody else's server has no server of their own, so for the far terrain the same files (they are in the mod, not on the server) are read here.
 */
public final class DynamicTreesData {
    private static final String MOD = "dynamictrees";
    private static final String BIOME_LISTS = "com.ferreusveritas.dynamictrees.deserialisation.BiomeListDeserialiser";
    private static final String RESOURCES = "com.ferreusveritas.dynamictrees.resources.Resources";
    private static final String CONFIG = "com.ferreusveritas.dynamictrees.init.DTConfigs";
    private static final String ADD_TREES = "com.ferreusveritas.dynamictrees.worldgen.biomemodifiers.AddDynamicTreesBiomeModifier";
    /** the features the mod's own modifier adds, in its order */
    private static final List<String> TREES = List.of("cave_rooted_tree", "dynamic_tree");
    private static volatile Registry<Biome> biomes;

    private DynamicTreesData() {}

    /** Reads the mod's data for these biomes when no server did. Call it before the biome modifiers are applied, some of which are this mod's. */
    public static void read(RegistryAccess access) {
        if (!ModList.get().isLoaded(MOD) || ServerLifecycleHooks.getCurrentServer() != null) return;
        try {
            biomes = access.registryOrThrow(Registries.BIOME);
            answerBiomes();
            Object manager = Class.forName(RESOURCES).getField("MANAGER").get(null);
            CompletableFuture<?>[] files = (CompletableFuture<?>[]) manager.getClass().getMethod("prepareReload", Executor.class, Executor.class).invoke(manager, (Executor) Runnable::run, (Executor) Runnable::run);
            CompletableFuture.allOf(files).join();
            onClientThread(() -> {
                try {
                    manager.getClass().getMethod("reload", CompletableFuture[].class).invoke(manager, (Object) files);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e.getCause() == null ? e : e.getCause());
                }
            });
            VoxySeedGen.LOGGER.info("Voxy SeedGen read the trees of Dynamic Trees, which the server you are on keeps to itself");
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read the data of Dynamic Trees; its trees are missing from the far terrain", e);
        }
    }

    /** the kinds of trees are drawn by the client's thread, so they are changed there too; if it is busy waiting for this very thread, here */
    private static void onClientThread(Runnable work) {
        AtomicBoolean taken = new AtomicBoolean();
        CompletableFuture<Void> done = Minecraft.getInstance().submit(() -> {
            if (taken.compareAndSet(false, true)) work.run();
        });
        try {
            done.get(4L, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            if (taken.compareAndSet(false, true)) work.run();
            else done.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        }
    }

    /** the mod asks a constant for the biomes, which asks the running server: without one it gets the ones read here */
    private static void answerBiomes() throws ReflectiveOperationException {
        Field field = Class.forName(BIOME_LISTS).getField("DELAYED_BIOME_REGISTRY");
        Object before = field.get(null);
        if (before instanceof Biomes) return;
        @SuppressWarnings("unchecked")
        Supplier<Registry<Biome>> theirs = (Supplier<Registry<Biome>>) before;
        UnsafeUtil.putStatic(field, new Biomes(theirs));
    }

    private record Biomes(Supplier<Registry<Biome>> theirs) implements Supplier<Registry<Biome>> {
        @Override
        public Registry<Biome> get() {
            Registry<Biome> read = biomes;
            return read == null || ServerLifecycleHooks.getCurrentServer() != null ? this.theirs.get() : read;
        }
    }

    /** whether the mod's data came from here and no server answers for it */
    public static boolean answers() {
        return biomes != null && ServerLifecycleHooks.getCurrentServer() == null;
    }

    /** {@code Species.shouldOverrideCommon} without its question for a running server */
    @SuppressWarnings("unchecked")
    public static boolean overridesCommon(Object species, BlockGetter level, BlockPos trunk) {
        try {
            Object rule = CommonOverride.FIELD.get(species);
            return rule != null && ((BiPredicate<BlockGetter, BlockPos>) rule).test(level, trunk);
        } catch (IllegalAccessException | RuntimeException | LinkageError e) {
            return false; // the mod's own answer without a server
        }
    }

    private static final class CommonOverride {
        static final Field FIELD;

        static {
            try {
                FIELD = Class.forName("com.ferreusveritas.dynamictrees.tree.species.Species").getDeclaredField("commonOverride");
                FIELD.setAccessible(true);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
    }

    /** the mod's modifier that adds its trees takes them from the running server; this does the same with {@code access} */
    public static boolean addsTrees(BiomeModifier modifier) {
        return modifier.getClass().getName().equals(ADD_TREES);
    }

    public static void addTrees(RegistryAccess access, BiomeModifier.Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        if (phase != BiomeModifier.Phase.ADD || !growsTrees()) return;
        Registry<PlacedFeature> features = access.registryOrThrow(Registries.PLACED_FEATURE);
        for (String name : TREES) {
            Holder<PlacedFeature> feature = features.getHolderOrThrow(ResourceKey.create(Registries.PLACED_FEATURE, new ResourceLocation(MOD, name)));
            builder.getGenerationSettings().addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, feature);
        }
    }

    private static boolean growsTrees() {
        try {
            Object value = Class.forName(CONFIG).getField("WORLD_GEN").get(null);
            return !(value instanceof net.minecraftforge.common.ForgeConfigSpec.ConfigValue<?> config) || Boolean.TRUE.equals(config.get());
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return true;
        }
    }
}
