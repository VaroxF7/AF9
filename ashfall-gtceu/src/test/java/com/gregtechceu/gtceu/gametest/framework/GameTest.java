package com.gregtechceu.gtceu.gametest.framework;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a {@code (GameTestHelper)} method that is a test in the world. The game has these as registry entries by now,
 * {@link GameTestRegistration} makes the entries from the methods.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface GameTest {

    /** The structure to run in, see {@code data/gtceu/structure}. */
    String template() default "empty";

    String batch() default "defaultBatch";

    int timeoutTicks() default 100;

    long setupTicks() default 0;

    boolean required() default true;
}
