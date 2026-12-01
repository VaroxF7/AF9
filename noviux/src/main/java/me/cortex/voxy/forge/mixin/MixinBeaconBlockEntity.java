package me.cortex.voxy.forge.mixin;

import me.cortex.voxy.forge.NoviuxBeacons;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Beacon beams in LODs: every ticking beacon tells {@link NoviuxBeacons} once a second whether it has a beam. In singleplayer / when hosting this is the
 * internal server's beacon (the real state), on a remote server the client's own copy. Read only: the beacon is not changed. In the "client" mixin list,
 * so a dedicated server never gets it. Vanilla target without refmap, so the SRG name is listed next to the mapped one.
 */
@Mixin(value = BeaconBlockEntity.class, remap = false)
public abstract class MixinBeaconBlockEntity {
    @Unique
    private int noviux$ticks;

    @Inject(method = {"tick", "m_155107_"}, at = @At("TAIL"), remap = false)
    private static void noviux$reportBeam(Level level, BlockPos pos, BlockState state, BeaconBlockEntity beacon, CallbackInfo ci) {
        var self = (MixinBeaconBlockEntity) (Object) beacon;
        if (++self.noviux$ticks % 20 != 0) return;
        //a freshly loaded beacon has no beam until it checked its column and pyramid (a few seconds): only after that does "no beam" mean off
        NoviuxBeacons.observe(level, beacon, self.noviux$ticks >= 200);
    }
}
