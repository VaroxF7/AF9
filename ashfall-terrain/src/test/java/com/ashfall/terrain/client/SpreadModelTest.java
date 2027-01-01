package com.ashfall.terrain.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/** The connected texture has to run on over every block edge, also below zero. */
class SpreadModelTest {

    @Test
    void neighboursShowNeighbouringParts() {
        int n = 8;
        for (Direction side : Direction.values()) {
            // what lies to the right and below on a face, for somebody who looks at it (floors: north is up, ceilings: south is up)
            Direction right = side.getAxis() == Direction.Axis.Y ? Direction.EAST : side.getCounterClockWise();
            Direction below = side == Direction.UP ? Direction.SOUTH : side == Direction.DOWN ? Direction.NORTH : Direction.DOWN;
            for (int p = -20; p < 20; p++) {
                int here = SpreadModel.part(side, p, p + 3, -p, n);
                int toRight = SpreadModel.part(side, p + right.getStepX(), p + 3 + right.getStepY(), -p + right.getStepZ(), n);
                int under = SpreadModel.part(side, p + below.getStepX(), p + 3 + below.getStepY(), -p + below.getStepZ(), n);
                assertEquals(here / n * n + (here % n + 1) % n, toRight, side + " right of " + p);
                assertEquals((here + n) % (n * n), under, side + " below " + p);
            }
        }
    }
}
