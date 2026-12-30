package com.ashfall.terrain.api;

/**
 * Classification of hydrological surface water features computed by the clean-room
 * {@link com.ashfall.terrain.hydrology.WatershedGraph}.
 */
public enum HydrologyKind {
    NONE((byte) 0),
    STREAM((byte) 1),
    RIVER((byte) 2),
    ALPINE_LAKE((byte) 3),
    WATERFALL((byte) 4);

    private final byte code;

    HydrologyKind(byte code) {
        this.code = code;
    }

    public byte code() {
        return code;
    }

    public static HydrologyKind fromCode(byte code) {
        return switch (code) {
            case 1 -> STREAM;
            case 2 -> RIVER;
            case 3 -> ALPINE_LAKE;
            case 4 -> WATERFALL;
            default -> NONE;
        };
    }
}
