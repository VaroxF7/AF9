//Track B SuperBatchMDICBackend (-Dnoviux.backend=supermdic): shared layout of the compaction passes.
// 4 batches: 0 opaque near, 1 opaque far, 2 temporal near, 3 temporal far. "far" = the section's nearest AABB point is beyond the
// distance where vanilla terrain can still bound it (handoff 05 §2 rule 4), so its fragments skip the vanilla bound test.
// Batch b owns quad refs [batchBase[b], batchBase[b]+batchCap[b]) and runs [b*MAX_RUNS, (b+1)*MAX_RUNS).
// Draw commands that do not fit (run or quad capacity) are copied unchanged into the fallback lists (0 opaque, 1 temporal) and drawn
// by the normal per-section MDIC path, so an overflow never opens holes.

#define BATCH_COUNT 4

struct SuperRun {
    uint srcQuadStart;
    uint quadCount;
    uint drawId;
    uint dstOffset;//relative to the batch's ref base
};

layout(binding = SUPERBATCH_STATE_BINDING, std430) restrict buffer SuperBatchState {
    uint batchQuadCount[BATCH_COUNT];//quads requested (may exceed the capacity, then the excess went to the fallback)
    uint batchRunCount[BATCH_COUNT];
    uint fallbackCount[2];
    uint overflowed;
    uint _pad0;
    uvec4 batchBase;//quad ref base per batch (set by the CPU once)
    uvec4 batchCap;//quad ref capacity per batch (set by the CPU once)
};
