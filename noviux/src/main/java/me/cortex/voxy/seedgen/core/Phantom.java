package me.cortex.voxy.seedgen.core;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import sun.misc.Unsafe;

/** Makes the stand-in level, chunk source and server of {@link SeedLevel}: objects of the game's own classes whose constructors (which open a save folder and start threads) never run. */
final class Phantom {
    private static final Unsafe UNSAFE;

    static {
        try {
            Field field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            UNSAFE = (Unsafe) field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private Phantom() {}

    static <T> T allocate(Class<T> type) {
        try {
            return type.cast(UNSAFE.allocateInstance(type));
        } catch (InstantiationException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Sets every instance field that {@code declaring} declares with exactly the type {@code fieldType} (the field names differ between the development and the
     * shipped game, the types do not). Used for the few public fields other mods read directly instead of through a method, such as {@code level.random}.
     */
    @SuppressWarnings("deprecation")
    static void setFields(Object target, Class<?> declaring, Class<?> fieldType, Object value) {
        for (Field field : declaring.getDeclaredFields()) {
            if (field.getType() == fieldType && !Modifier.isStatic(field.getModifiers())) {
                UNSAFE.putObject(target, UNSAFE.objectFieldOffset(field), value);
            }
        }
    }
}
