package me.cortex.voxy.seedgen.terrain;

import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * Novigen's own blocks (rock types, sand layers, sea plants, wild plants, ...) for unit tests, which have no Forge registry events: every block of the mod's deferred
 * register is made and put into its registry object, so {@code NovigenRocks.raw} and the populators find them and the layers and plants are drawn like in the game.
 * The blocks are not in the vanilla registry, so {@link #name} gives their id.
 */
final class NovigenTestBlocks {
    private static final Map<Block, String> NAMES = new IdentityHashMap<>();
    private static boolean done;

    private NovigenTestBlocks() {
    }

    /** makes the blocks once and rebuilds the block state caches (vanilla's ran before they existed) */
    @SuppressWarnings("unchecked")
    static synchronized void register() throws Exception {
        if (done) return;
        done = true;
        // the game fills the block state list and the shape/solidity caches of every state when its registries are built; a unit test has no registry events, so every
        // state would answer "not solid, no fluid" (heightmaps and every survival check read them)
        for (Block block : BuiltInRegistries.BLOCK) {
            block.getStateDefinition().getPossibleStates().forEach(BlockBehaviour.BlockStateBase::initCache);
        }
        // vanilla's fluid types (empty, water, lava) are objects of Forge's registry too: fluid checks (sugar cane, ponds) ask them
        try {
            Field entries = DeferredRegister.class.getDeclaredField("entries");
            entries.setAccessible(true);
            Field value = RegistryObject.class.getDeclaredField("value");
            value.setAccessible(true);
            // and the biome modifier serializers (add_features, remove_features, ...) the data's biome modifiers are read with
            for (String name : new String[] {"VANILLA_FLUID_TYPES", "BIOME_MODIFIER_SERIALIZERS"}) {
                Field registerField = net.minecraftforge.common.ForgeMod.class.getDeclaredField(name);
                registerField.setAccessible(true);
                @SuppressWarnings("unchecked")
                Map<RegistryObject<Object>, Supplier<?>> objects = (Map<RegistryObject<Object>, Supplier<?>>) entries.get(registerField.get(null));
                for (Map.Entry<RegistryObject<Object>, Supplier<?>> e : objects.entrySet()) {
                    value.set(e.getKey(), e.getValue().get());
                }
            }
        } catch (Throwable t) {
            System.out.println("NovigenTestBlocks: could not make the fluid types (" + t + ")");
        }
        Class.forName("novigen.NovigenRocks");
        Field entriesField = DeferredRegister.class.getDeclaredField("entries");
        entriesField.setAccessible(true);
        Field valueField = RegistryObject.class.getDeclaredField("value");
        valueField.setAccessible(true);
        Map<RegistryObject<Block>, Supplier<? extends Block>> entries = (Map<RegistryObject<Block>, Supplier<? extends Block>>) entriesField.get(novigen.NovigenBlocks.BLOCKS);
        int made = 0;
        // a Block asks the block registry for its holder when it is made, which a frozen registry refuses: open it for the moment
        Object registry = BuiltInRegistries.BLOCK;
        Class<?> wrapper = registry.getClass();
        while (wrapper != Object.class && !wrapper.getName().equals("net.minecraftforge.registries.NamespacedWrapper")) wrapper = wrapper.getSuperclass();
        Field forgeFrozen = wrapper.getDeclaredField("frozen"); // Forge's wrapper keeps its own flag (the game's field names are not the readable ones here)
        forgeFrozen.setAccessible(true);
        boolean forgeWas = forgeFrozen.getBoolean(registry);
        forgeFrozen.setBoolean(registry, false);
        net.minecraftforge.registries.ForgeRegistry<Block> forgeRegistry = (net.minecraftforge.registries.ForgeRegistry<Block>) net.minecraftforge.registries.ForgeRegistries.BLOCKS;
        boolean lockedWas = forgeRegistry.isLocked();
        forgeRegistry.unfreeze();
        try {
            made = makeAll(entries, valueField);
        } finally {
            if (lockedWas) forgeRegistry.freeze();
            forgeFrozen.setBoolean(registry, forgeWas);
        }
        // the holders the new blocks asked for are never bound (they are not registered): take them out of the registry's list of unbound ones, which its freeze rejects
        for (Class<?> c = registry.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || !Map.class.isAssignableFrom(f.getType())) continue;
                f.setAccessible(true);
                Object map = f.get(registry);
                if (map instanceof Map<?, ?> m) m.keySet().removeIf(k -> k instanceof Block b && NAMES.containsKey(b));
            }
        }
        System.out.println("NovigenTestBlocks: " + made + " of " + entries.size() + " novigen blocks made");
    }

    private static int makeAll(Map<RegistryObject<Block>, Supplier<? extends Block>> entries, Field valueField) throws Exception {
        int made = 0;
        for (Map.Entry<RegistryObject<Block>, Supplier<? extends Block>> entry : entries.entrySet()) {
            try {
                Block block = entry.getValue().get();
                net.minecraft.core.Registry.register(BuiltInRegistries.BLOCK, entry.getKey().getId(), block);
                valueField.set(entry.getKey(), block);
                NAMES.put(block, entry.getKey().getId().toString());
                block.getStateDefinition().getPossibleStates().forEach(BlockBehaviour.BlockStateBase::initCache);
                made++;
            } catch (Throwable t) {
                System.out.println("NovigenTestBlocks: could not make " + entry.getKey().getId() + " (" + t + ")" + (made == 0 ? " at " + java.util.Arrays.toString(java.util.Arrays.copyOf(t.getStackTrace(), 6)) : ""));
            }
        }
        return made;
    }

    static String name(Block block) {
        String own = NAMES.get(block);
        return own != null ? own : String.valueOf(BuiltInRegistries.BLOCK.getKey(block));
    }
}
