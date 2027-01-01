package com.ashfall.terrain.block;

import net.minecraft.util.StringRepresentable;

/** The torn edge that ice or rime draws over the top of the rock beside it. */
public enum IceEdge implements StringRepresentable {
    NONE("none"), GLACIER("glacier"), RIME("rime");

    private final String id;

    IceEdge(String id) {
        this.id = id;
    }

    @Override
    public String getSerializedName() {
        return id;
    }
}
