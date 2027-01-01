package brachy.modularui.utils;

/**
 * Mouse button ids as used by ModularUI: 0 = left, 1 = right, 2 = middle, 3+ = other buttons.
 * <p>
 * Since 26.4 the ids the game uses for mouse buttons are 1 = left, 2 = middle, 3 = right, 4+ = other buttons. All widget
 * callbacks and packets of this library keep the old ids, which are also the ids used for container clicks.
 */
public final class MouseButtons {

    public static final int LEFT = 0;
    public static final int RIGHT = 1;
    public static final int MIDDLE = 2;

    private MouseButtons() {}

    public static int fromVanilla(int button) {
        return switch (button) {
            case 1 -> LEFT;
            case 2 -> MIDDLE;
            case 3 -> RIGHT;
            default -> button - 1;
        };
    }

    public static int toVanilla(int button) {
        return switch (button) {
            case LEFT -> 1;
            case RIGHT -> 3;
            case MIDDLE -> 2;
            default -> button + 1;
        };
    }
}
