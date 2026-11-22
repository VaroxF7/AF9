
//All the screenspace computuation code, hiz culling + size/screenspace AABB size computation
// to determin whether child node should be visited
// it controls the actions of the traversal logic
//NOTEEE!!! SO can do a few things, technically since atm its split not useing persistent threads
// can use mesh shaders to do rasterized occlution directly with a meshdrawindirect, one per layer
//Persistent threads might still be viable/usable since the inital lods supplied to the culler are mixed level
// (basiclly the minimum guarenteed value, like dont supply a top level lod right in front of the camera, since that is guarenteed not to, never be that level)
// do this based on camera distance computation

//changing the base level/root of the graph for some nodes can be really tricky and incorrect so might not be worth it but it should help
// substantually for performance (for both persistent threads and incremental)


layout(binding = HIZ_BINDING) uniform sampler2D hizDepthSampler;

//TODO: maybe do spher bounds aswell? cause they have different accuracies but are both over estimates (liberals (non conservative xD))
// so can do &&

bool within(vec2 a, vec2 b, vec2 c) {
    return all(lessThan(a,b)) && all(lessThan(b, c));
}

bool within(vec3 a, vec3 b, vec3 c) {
    return all(lessThan(a,b)) && all(lessThan(b, c));
}

bool within(float a, float b, float c) {
    return a<b && b<c;
}

float crossMag(vec2 a, vec2 b) {
    return abs(a.x*b.y-b.x*a.y);
}

bool checkPointInView(vec4 point) {
    return within(vec3(-point.w,-point.w,0.0f), point.xyz, vec3(point.w));
}

vec3 minBB = vec3(0.0f);
vec3 maxBB = vec3(0.0f);
bool insideFrustum = false;

float screenSize = 0.0f;
bool crossesCameraPlane = false;

UnpackedNode node22;
//Sets up screenspace with the given node id, returns true on success false on failure/should not continue
//Accesses data that is setup in the main traversal and is just shared to here
void setupScreenspace(in UnpackedNode node) {
    //TODO: Need to do aabb size for the nodes, it must be an overesimate of all the children

    node22 = node;
    /*
    Transform transform = transforms[getTransformIndex(node)];

    vec3 point = VP*(((transform.transform*vec4((node.pos<<node.lodLevel) - transform.originPos.xyz, 1))
                    + (transform.worldPos.xyz-camChunkPos))-camSubChunk);
                    */


    vec3 basePos = vec3(((node.pos<<node.lodLevel)-camSecPos)<<5)-camSubSecPos;

    insideFrustum = !outsideFrustum(frustum, basePos, float(32<<node.lodLevel));

    //Fast exit
    if (!insideFrustum) {
        return;
    }

    vec4 P000 = VP * vec4(basePos, 1);
    mat3x4 Axis = mat3x4(VP) * float(32<<node.lodLevel);

    vec4 P100 = Axis[0] + P000;
    vec4 P001 = Axis[2] + P000;
    vec4 P101 = Axis[2] + P100;
    vec4 P010 = Axis[1] + P000;
    vec4 P110 = Axis[1] + P100;
    vec4 P011 = Axis[1] + P001;
    vec4 P111 = Axis[1] + P101;

    //A corner on or behind the camera plane (w <= 0) flips sign in the perspective divide, so the projected bounds and the screen size
    // would be garbage (a node around the camera could be Hi-Z culled or never descended into). Such a node covers the camera: treat it
    // as filling the whole screen, never Hi-Z cull it and always descend.
    if (min(min(min(P000.w, P100.w), min(P001.w, P101.w)), min(min(P010.w, P110.w), min(P011.w, P111.w))) <= 0.0f) {
        minBB = vec3(0.0f);
        maxBB = vec3(1.0f);
        screenSize = 1.0e30f;
        crossesCameraPlane = true;
        return;
    }
    crossesCameraPlane = false;

    //Perspective divide + convert to screenspace (i.e. range 0->1 if within viewport)
#ifdef USE_REVERSE_Z
    //Track B Reverse-Z: GL_ZERO_TO_ONE clip control, the NDC depth already is the window depth (near 1, far 0)
    #define TO_SCREEN(P) vec3((P.xy/P.w) * 0.5f + 0.5f, P.z/P.w)
#else
    #define TO_SCREEN(P) ((P.xyz/P.w) * 0.5f + 0.5f)
#endif
    vec3 p000 = TO_SCREEN(P000);
    vec3 p100 = TO_SCREEN(P100);
    vec3 p001 = TO_SCREEN(P001);
    vec3 p101 = TO_SCREEN(P101);
    vec3 p010 = TO_SCREEN(P010);
    vec3 p110 = TO_SCREEN(P110);
    vec3 p011 = TO_SCREEN(P011);
    vec3 p111 = TO_SCREEN(P111);
    #undef TO_SCREEN


    {//Compute exact screenspace size
        float ssize = 0;
        {//Faces from 0,0,0

            vec2 A = p100.xy-p000.xy;
            vec2 B = p010.xy-p000.xy;
            vec2 C = p001.xy-p000.xy;
            ssize += crossMag(A,B);
            ssize += crossMag(A,C);
            ssize += crossMag(C,B);
        }
        {//Faces from 1,1,1
            vec2 A = p011.xy-p111.xy;
            vec2 B = p101.xy-p111.xy;
            vec2 C = p110.xy-p111.xy;
            ssize += crossMag(A,B);
            ssize += crossMag(A,C);
            ssize += crossMag(C,B);
        }
        ssize *= 0.5f;//Half the size since we did both back and front area
        screenSize = ssize;
    }

    minBB = min(min(min(p000, p100), min(p001, p101)), min(min(p010, p110), min(p011, p111)));
    maxBB = max(max(max(p000, p100), max(p001, p101)), max(max(p010, p110), max(p011, p111)));

    minBB = clamp(minBB, vec3(0), vec3(1));
    maxBB = clamp(maxBB, vec3(0), vec3(1));
}

//Checks if the node is implicitly culled (outside frustum)
bool outsideFrustum() {
    return !insideFrustum;// maxW < 16 is a trick where 16 is the near plane

    //|| any(lessThanEqual(minBB, vec3(0.0f, 0.0f, 0.0f))) || any(lessThanEqual(vec3(1.0f, 1.0f, 1.0f), maxBB));
}

bool isCulledByHiz() {
    if (crossesCameraPlane) {
        return false;
    }
    ivec2 hizSize = ivec2(packedHizSize>>16,packedHizSize&0xFFFF);
    vec2 size = (maxBB.xy-minBB.xy)*vec2(hizSize);
    int maxLevel = textureQueryLevels(hizDepthSampler)-1;

#ifdef USE_HIZ_MINMAX
    // 1-tap hardware 2x2 min/max reduction via GL_ARB_texture_filter_minmax (replaces 4..16 serial texelFetch taps)
    int ml = clamp(int(ceil(log2(max(max(size.x, size.y), 1.0)))) - 1, 0, maxLevel);
    ivec2 mipSize = max(ivec2(1), hizSize >> ml);
    ivec2 mn = clamp(ivec2(floor(minBB.xy * vec2(mipSize))), ivec2(0), mipSize - 1);
    ivec2 mx = clamp(ivec2(floor(maxBB.xy * vec2(mipSize))), ivec2(0), mipSize - 1);
    if (mx.x - mn.x > 1 || mx.y - mn.y > 1) {
        ml = min(ml + 1, maxLevel);
        mipSize = max(ivec2(1), hizSize >> ml);
        mn = clamp(ivec2(floor(minBB.xy * vec2(mipSize))), ivec2(0), mipSize - 1);
        mx = clamp(ivec2(floor(maxBB.xy * vec2(mipSize))), ivec2(0), mipSize - 1);
    }
    vec2 tapUv = (vec2(mn) + 0.5 + 0.5 * vec2(mx - mn)) / vec2(mipSize);
    float pointSample = textureLod(hizDepthSampler, tapUv, float(ml)).r;
#ifdef USE_REVERSE_Z
    return pointSample >= maxBB.z;
#else
    return pointSample <= minBB.z;
#endif
#else
    float miplevel = log2(max(max(size.x, size.y),1));

    miplevel = floor(miplevel)-1;
    miplevel = clamp(miplevel, 0, maxLevel);

    int ml = int(miplevel);
    ivec2 ssize = max(ivec2(1), hizSize>>ml);
    ivec2 mxbb = min(ivec2(maxBB.xy*ssize),ssize-1);
    ivec2 mnbb = ivec2(minBB.xy*ssize);

#ifdef USE_REVERSE_Z
    //Track B Reverse-Z: the Hi-Z holds the min (farthest) depth, the node's nearest depth is maxBB.z
    float pointSample = 2.0f;
    for (int x = mnbb.x; x<=mxbb.x; x++) {
        for (int y = mnbb.y; y<=mxbb.y; y++) {
            pointSample = min(texelFetch(hizDepthSampler, ivec2(x, y), ml).r, pointSample);
        }
    }
    return pointSample>=maxBB.z;
#else
    float pointSample = -1.0f;
    for (int x = mnbb.x; x<=mxbb.x; x++) {
        for (int y = mnbb.y; y<=mxbb.y; y++) {
            float sp = texelFetch(hizDepthSampler, ivec2(x, y), ml).r;
            pointSample = max(sp, pointSample);
        }
    }
    return pointSample<=minBB.z;
#endif
#endif
}



//Returns if we should decend into its children or not
bool shouldDecend() {
    return screenSize > minSSS;
}