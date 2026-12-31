package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import net.minecraft.SharedConstants;
import net.minecraft.Util;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.ashfall.terrain.util.ContinentalNoise;

/** The terrain fill leaves Minecraft's worldgen mailbox for the background pool, and the continent noise can take many threads at once. */
class TerraParallelFillTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
    }

    @Test
    void fillMovesToTheBackgroundPoolOnlyWhenCalledFromIt() throws Exception {
        Executor mailbox = Runnable::run;
        assertSame(mailbox, TerraChunkGenerator.fillExecutor(mailbox), "a caller on its own thread keeps its executor");
        var pool = Util.backgroundExecutor();
        assertSame(pool, pool.submit(() -> TerraChunkGenerator.fillExecutor(mailbox)).get(), "from the background pool the fill goes to the pool");
    }

    @Test
    void continentNoiseAnswersTheSameFromManyThreads() throws Exception {
        ContinentalNoise alone = new ContinentalNoise(42L);
        List<int[]> points = new ArrayList<>();
        java.util.Random r = new java.util.Random(3L);
        for (int i = 0; i < 4000; i++) points.add(new int[] {r.nextInt(400_000) - 200_000, r.nextInt(400_000) - 200_000});
        float[] expected = new float[points.size()];
        for (int i = 0; i < expected.length; i++) expected[i] = alone.getValue(points.get(i)[0], points.get(i)[1]);

        var threads = Executors.newFixedThreadPool(8);
        try {
            for (int round = 0; round < 5; round++) {
                ContinentalNoise shared = new ContinentalNoise(42L); // empty caches, filled by all threads at once
                List<Callable<Void>> tasks = new ArrayList<>();
                for (int t = 0; t < 8; t++) {
                    int first = t * 500;
                    tasks.add(() -> {
                        for (int k = 0; k < points.size(); k++) {
                            int i = (first + k) % points.size();
                            assertEquals(expected[i], shared.getValue(points.get(i)[0], points.get(i)[1]), "point " + i);
                        }
                        return null;
                    });
                }
                for (var done : threads.invokeAll(tasks)) done.get();
            }
        } finally {
            threads.shutdownNow();
        }
    }
}
