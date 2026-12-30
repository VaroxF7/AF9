package brachy.modularui.drawable.schema;

import brachy.modularui.utils.BlockPosUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import lombok.Getter;
import org.joml.Vector3f;
import org.joml.Vector3fc;

public class BoxSchema extends PosListSchema {

    public static BoxSchema of(Level level, BlockPos center, int r) {
        return new BoxSchema(level, center.offset(-r, -r, -r), center.offset(r, r, r));
    }

    @Getter
    private final Level level;
    @Getter
    private final BlockPos min, max;
    private final Vector3f center;
    private final BoundingBox bounds;

    public BoxSchema(Level level, BlockPos min, BlockPos max) {
        super(level, BlockPos.betweenClosed(min, max));
        this.level = level;
        this.min = BlockPosUtil.getMin(min, max);
        this.max = BlockPosUtil.getMax(min, max);
        this.center = BlockPosUtil.getCenterF(min, max.offset(1, 1, 1));
        this.bounds = BoundingBox.fromCorners(min, max);
    }

    @Override
    public Vector3fc getFocus() {
        return center;
    }

    @Override
    public BlockPos getOrigin() {
        return min;
    }

    @Override
    public boolean containsPos(BlockPos pos) {
        return bounds.isInside(pos);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof BoxSchema entries)) return false;

        return level.equals(entries.level) && min.equals(entries.min) && max.equals(entries.max) &&
                center.equals(entries.center);
    }

    @Override
    public int hashCode() {
        int result = level.hashCode();
        result = 31 * result + min.hashCode();
        result = 31 * result + max.hashCode();
        result = 31 * result + center.hashCode();
        return result;
    }
}
