package me.cortex.voxy.forge.mixin;

import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Makes {@code JoCode} rotation state thread-local so concurrent SeedGen / C2ME worldgen workers
 * calling {@code JoCode.generate(ctx)} on shared {@code JoCodeRegistry} singletons never overwrite
 * each other's {@code facingMap}/{@code unfacingMap} mid-tree.
 *
 * <p>Optional ({@code @Pseudo}, {@code require = 0}): inert when DynamicTrees is not installed.
 */
@Pseudo
@Mixin(targets = "com.ferreusveritas.dynamictrees.worldgen.JoCode", remap = false)
public class MixinJoCode {
    @Shadow(remap = false)
    public byte[] instructions;

    @Shadow(remap = false)
    @Final
    private byte[][] dirmap;

    @Shadow(remap = false)
    private byte[] unfacingMap;

    @Unique
    private final ThreadLocal<byte[]> noviux$tlFacingMap = new ThreadLocal<>();

    @Unique
    private final ThreadLocal<byte[]> noviux$tlUnfacingMap = new ThreadLocal<>();

    @Inject(
            method = "setFacing(Lnet/minecraft/core/Direction;)Lcom/ferreusveritas/dynamictrees/worldgen/JoCode;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void noviux$setFacingThreadLocal(Direction facing, CallbackInfoReturnable<Object> cir) {
        int num = facing.ordinal();
        int unum = (num == 4) ? 5 : (num == 5 ? 4 : num);
        this.noviux$tlFacingMap.set(this.dirmap[num]);
        this.noviux$tlUnfacingMap.set(this.dirmap[unum]);
        cir.setReturnValue(this);
    }

    @Inject(
            method = "getCode(I)I",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void noviux$getCodeThreadLocal(int pos, CallbackInfoReturnable<Integer> cir) {
        byte[] map = this.noviux$tlUnfacingMap.get();
        if (map == null) {
            map = this.unfacingMap;
        }
        cir.setReturnValue((int) map[this.instructions[pos]]);
    }

    @Inject(
            method = "rotate(Lnet/minecraft/core/Direction;)Lcom/ferreusveritas/dynamictrees/worldgen/JoCode;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void noviux$rotateThreadLocal(Direction facing, CallbackInfoReturnable<Object> cir) {
        int num = facing.ordinal();
        int unum = (num == 4) ? 5 : (num == 5 ? 4 : num);
        byte[] fmap = this.dirmap[num];
        this.noviux$tlFacingMap.set(fmap);
        this.noviux$tlUnfacingMap.set(this.dirmap[unum]);
        for (int i = 0; i < this.instructions.length; i++) {
            this.instructions[i] = fmap[this.instructions[i]];
        }
        cir.setReturnValue(this);
    }
}
