package com.ashfall.core.ui;

/** A point, in pixels. */
public final class Position {

    public static final Position ORIGIN = new Position(0, 0);

    public final int x, y;

    public Position(int x, int y) {
        this.x = x;
        this.y = y;
    }

    public Position add(Position other) {
        return new Position(x + other.x, y + other.y);
    }
}
