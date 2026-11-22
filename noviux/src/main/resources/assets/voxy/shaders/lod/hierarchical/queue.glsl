#define SENTINAL_OUT_OF_BOUNDS uint(-1)

layout(location = NODE_QUEUE_INDEX_BINDING) uniform uint queueIdx;

layout(binding = NODE_QUEUE_META_BINDING, std430) restrict buffer NodeQueueMeta {
    uvec4 nodeQueueMetadata[MAX_ITERATIONS];
};

layout(binding = NODE_QUEUE_SOURCE_BINDING, std430) restrict readonly buffer NodeQueueSource {
    uint[] nodeQueueSource;
};

layout(binding = NODE_QUEUE_SINK_BINDING, std430) restrict writeonly buffer NodeQueueSink {
    uint[] nodeQueueSink;
};

uint getCurrentNode() {
    if (nodeQueueMetadata[queueIdx].w <= gl_GlobalInvocationID.x) {
        return SENTINAL_OUT_OF_BOUNDS;
    }
    return nodeQueueSource[gl_GlobalInvocationID.x];
}


//TODO: limit the size/writing out of bounds
uint nodePushIndex = -1;

//Reserves nodeCount slots in the next iteration's queue and grows that iteration's indirect dispatch so it covers them.
// The dispatch size must end up as ceil(total/LOCAL_SIZE): every reservation [index, index+nodeCount) adds the number of workgroup
// boundaries it crosses, which telescopes to exactly that. (Upstream added ((index+LOCAL_SIZE)>>BITS)-(index>>BITS), which is 1 on every
// call whatever nodeCount is, so the next iteration ran one workgroup per pushing thread: 4x-32x more empty workgroups than nodes.)
void reserveNodes(uint nodeCount, uint index) {
    uint inc = ((index+nodeCount+LOCAL_SIZE-1)>>LOCAL_SIZE_BITS)-((index+LOCAL_SIZE-1)>>LOCAL_SIZE_BITS);
    if (inc != 0) {
        atomicAdd(nodeQueueMetadata[queueIdx+1].x, inc);
    }
}

//Must be reached by every invocation of the workgroup (uniform control flow, nodeCount 0 for threads without children) when
// SUBGROUP_AGGREGATE is defined: one atomic per subgroup instead of one per thread
void pushNodesInit(uint nodeCount) {
    //Debug
    #ifdef DEBUG
    if (queueIdx >= (MAX_ITERATIONS-1)) {
        if (nodeCount != 0) {
            printf("LOG: Traversal tried inserting a node into next iteration, which is outside max iteration bounds. GID: %d, count: %d", gl_GlobalInvocationID.x, nodeCount);
        }
        nodePushIndex = -1;
        return;
    }
    #endif

    #ifdef SUBGROUP_AGGREGATE
    uint total = subgroupAdd(nodeCount);
    uint prefix = subgroupExclusiveAdd(nodeCount);
    uint base = 0;
    if (subgroupElect() && total != 0) {
        base = atomicAdd(nodeQueueMetadata[queueIdx+1].w, total);
        reserveNodes(total, base);
    }
    //Only the elected invocation holds a non zero base
    base = subgroupMax(base);
    nodePushIndex = base + prefix;
    #else
    if (nodeCount == 0) {
        return;
    }
    uint index = atomicAdd(nodeQueueMetadata[queueIdx+1].w, nodeCount);
    reserveNodes(nodeCount, index);
    nodePushIndex = index;
    #endif
}

void pushNode(uint nodeId) {
    #ifdef DEBUG
    if (nodePushIndex == -1) {
        printf("LOG: Tried pushing node when push node wasnt successful. GID: %d, pushing: %d", gl_GlobalInvocationID.x, nodeId);
        return;
    }
    #endif
    nodeQueueSink[nodePushIndex++] = nodeId;
}

#define SIMPLE_QUEUE(type, name, bindingIndex) layout(binding = bindingIndex, std430) restrict buffer name##Struct { \
    type name##Index; \
    type##[] name; \
};