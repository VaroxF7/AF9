package com.gregtechceu.gtceu.gametest.framework;

import net.minecraft.gametest.framework.GameTestException;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import com.gregtechceu.gtceu.GTCEu;

import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInstance;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

import com.mojang.serialization.MapCodec;
import org.objectweb.asm.Type;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Registers the methods with {@link GameTest} of all classes with {@link GameTestHolder}. */
@EventBusSubscriber(modid = GTCEu.MOD_ID)
public class GameTestRegistration {

    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) throws ReflectiveOperationException {
        List<Class<?>> classes = new ArrayList<>();
        Map<String, List<Method>> setups = new HashMap<>();
        Type holder = Type.getType(GameTestHolder.class);
        for (var data : ModList.get().getModFileById(GTCEu.MOD_ID).getFile().getScanResult().getAnnotations()) {
            if (!data.annotationType().equals(holder)) continue;
            // not initialized yet, as tests keep item stacks in fields and those only work once a server runs
            Class<?> testClass = Class.forName(data.clazz().getClassName(), false,
                    GameTestRegistration.class.getClassLoader());
            classes.add(testClass);
            for (Method method : testClass.getDeclaredMethods()) {
                BeforeBatch setup = method.getAnnotation(BeforeBatch.class);
                if (setup != null) setups.computeIfAbsent(setup.batch(), $ -> new ArrayList<>()).add(method);
            }
        }

        Map<String, Holder<TestEnvironmentDefinition<?>>> batches = new HashMap<>();
        for (Class<?> testClass : classes) {
            String namespace = testClass.getAnnotation(GameTestHolder.class).value();
            for (Method method : testClass.getDeclaredMethods()) {
                GameTest test = method.getAnnotation(GameTest.class);
                if (test == null) continue;
                var batch = batches.computeIfAbsent(test.batch(), name -> event.registerEnvironment(
                        GTCEu.id(name.toLowerCase(Locale.ROOT)),
                        new Batch(setups.getOrDefault(name, List.of()))));
                String name = (testClass.getSimpleName() + "/" + method.getName()).toLowerCase(Locale.ROOT);
                event.registerTest(Identifier.fromNamespaceAndPath(namespace, name),
                        new MethodTest(method, new TestData<>(batch,
                                Identifier.fromNamespaceAndPath(namespace, test.template()), test.timeoutTicks(),
                                (int) test.setupTicks(), test.required())));
            }
        }
    }

    private static void invoke(Method method, Object argument) {
        try {
            method.setAccessible(true);
            Object owner = null;
            if (!Modifier.isStatic(method.getModifiers())) {
                Constructor<?> constructor = method.getDeclaringClass().getDeclaredConstructor();
                constructor.setAccessible(true);
                owner = constructor.newInstance();
            }
            method.invoke(owner, argument);
        } catch (InvocationTargetException e) {
            if (!(e.getCause() instanceof GameTestException)) {
                GTCEu.LOGGER.error("Unexpected exception in {}", method, e.getCause());
            }
            if (e.getCause() instanceof RuntimeException exception) throw exception;
            if (e.getCause() instanceof Error error) throw error;
            throw new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private record Batch(List<Method> setups) implements TestEnvironmentDefinition<Unit> {

        private static final MapCodec<Batch> CODEC = MapCodec.unit(new Batch(List.of()));

        @Override
        public Unit setup(ServerLevel level) {
            this.setups.forEach(method -> invoke(method, level));
            return Unit.INSTANCE;
        }

        @Override
        public void teardown(ServerLevel level, Unit data) {}

        @Override
        public MapCodec<Batch> codec() {
            return CODEC;
        }
    }

    /** The tests count from the floor below their structure, the game now counts from the structure itself. */
    private static class RaisedHelper extends GameTestHelper {

        private RaisedHelper(GameTestHelper helper) {
            super(helper.testInfo);
        }

        @Override
        public BlockPos absolutePos(BlockPos relativePos) {
            return super.absolutePos(relativePos.below());
        }

        @Override
        public BlockPos relativePos(BlockPos absolutePos) {
            return super.relativePos(absolutePos).above();
        }

        @Override
        public Vec3 absoluteVec(Vec3 relativeVec) {
            return super.absoluteVec(relativeVec.subtract(0, 1, 0));
        }

        @Override
        public Vec3 relativeVec(Vec3 absoluteVec) {
            return super.relativeVec(absoluteVec).add(0, 1, 0);
        }
    }

    private static class MethodTest extends GameTestInstance {

        private final Method method;

        private MethodTest(Method method, TestData<Holder<TestEnvironmentDefinition<?>>> info) {
            super(info);
            this.method = method;
        }

        @Override
        public void run(GameTestHelper helper) {
            invoke(this.method, new RaisedHelper(helper));
        }

        @Override
        public MapCodec<? extends GameTestInstance> codec() {
            return MapCodec.unit(this);
        }

        @Override
        protected MutableComponent typeDescription() {
            return Component.literal("GregTech");
        }
    }
}
