package me.cortex.voxy.seedgen.mixin;

import me.cortex.voxy.common.world.WorldEngine;
import me.cortex.voxy.commonImpl.WorldIdentifier;

import java.util.HashMap;
import java.util.concurrent.locks.StampedLock;

public interface VoxyWorldsAccessor {
    HashMap<WorldIdentifier, WorldEngine> voxyseedgen$worlds();
    StampedLock voxyseedgen$worldLock();
}
