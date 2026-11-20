#!/bin/bash
# compile-checks every noviux shader touched by Track B cloud session, in each variant the Java side builds
S="python3 $(dirname "$0")/shc.py"
fail=0
run() { $S "$@" || fail=1; }
CMD="-D TRANSLUCENT_WRITE_BASE=1024 -D TEMPORAL_OFFSET=500000 -D TRANSLUCENT_DISTANCE_BUFFER_BINDING=7"
run $CMD comp:voxy:lod/gl46/cmdgen.comp
run $CMD -D HAS_STATISTICS -D STATISTICS_BUFFER_BINDING=8 comp:voxy:lod/gl46/cmdgen.comp
run comp:voxy:lod/gl46/prep.comp
run vert:voxy:lod/gl46/cull/raster.vert frag:voxy:lod/gl46/cull/raster.frag
run -D TRANSLUCENT_WRITE_BASE=1024 -D TRANSLUCENT_DISTANCE_BUFFER_BINDING=5 -D TRANSLUCENT_OFFSET=400000 comp:voxy:lod/gl46/buildtranslucents.comp
for RZ in "" "-D USE_REVERSE_Z"; do
  run $RZ vert:voxy:lod/gl46/quads3.vert frag:voxy:lod/gl46/quads.frag
  run $RZ -D DARKENED_TINTING vert:voxy:lod/gl46/quads3.vert frag:voxy:lod/gl46/quads.frag
  run $RZ comp:voxy:hiz/hiz.comp
  run $RZ vert:voxy:chunkoutline/outline.vsh frag:voxy:chunkoutline/outline.fsh
  run $RZ comp:voxy:post/ssao.comp
  run $RZ -D EMIT_COLOUR vert:voxy:post/fullscreen.vert frag:voxy:post/blit_texture_depth_cutout.frag
  run $RZ -D EMIT_COLOUR -D USE_ENV_FOG -D HAS_FADE vert:voxy:post/fullscreen.vert frag:voxy:post/blit_texture_depth_cutout.frag
  run $RZ vert:voxy:post/fullscreen2.vert frag:voxy:post/setup_stencil_depth.frag
  TRAV="-D MAX_ITERATIONS=8 -D LOCAL_SIZE_BITS=6 -D MAX_REQUEST_QUEUE_SIZE=50 -D HIZ_BINDING=0 -D SCENE_UNIFORM_BINDING=1 -D REQUEST_QUEUE_BINDING=2 -D RENDER_QUEUE_BINDING=3 -D NODE_DATA_BINDING=4 -D NODE_QUEUE_INDEX_BINDING=5 -D NODE_QUEUE_META_BINDING=6 -D NODE_QUEUE_SOURCE_BINDING=7 -D NODE_QUEUE_SINK_BINDING=8 -D RENDER_TRACKER_BINDING=9"
  run $RZ $TRAV comp:voxy:lod/hierarchical/traversal_dev.comp
  run $RZ $TRAV -D SUBGROUP_AGGREGATE --glslang-only comp:voxy:lod/hierarchical/traversal_dev.comp
done
run -D USE_REVERSE_Z vert:voxy:post/fullscreen2.vert frag:voxy:post/write_far_depth.frag
run vert:voxy:post/fullscreen2.vert frag:voxy:post/noop.frag
# SuperBatch (Track B, -Dnoviux.backend=supermdic)
run -D MAX_RUNS=131072 -D FALLBACK_CAP=400000 -D OPAQUE_MAX=400000 -D TEMPORAL_MAX=100000 -D TEMPORAL_OFFSET=500000 comp:voxy:lod/superbatch/compact.comp
run -D MAX_RUNS=131072 comp:voxy:lod/superbatch/expand.comp
run -D CHUNK_QUADS=16380 -D MAX_CHUNKS=129 -D FALLBACK_CAP=400000 comp:voxy:lod/superbatch/cmds.comp
for RZ in "" "-D USE_REVERSE_Z"; do
  run $RZ -D SUPERBATCH vert:voxy:lod/gl46/quads3.vert frag:voxy:lod/gl46/quads.frag
  run $RZ -D SUPERBATCH -D NO_BOUND_TEST vert:voxy:lod/gl46/quads3.vert frag:voxy:lod/gl46/quads.frag
done
# VisBuffer (Track B, -Dnoviux.backend=visbuf)
run comp:voxy:lod/visbuf/resolve.comp
run -D DARKENED_TINTING comp:voxy:lod/visbuf/resolve.comp
run -D VISBUFFER vert:voxy:lod/gl46/quads3.vert frag:voxy:lod/gl46/quads.frag
run -D VISBUFFER -D USE_REVERSE_Z vert:voxy:lod/gl46/quads3.vert frag:voxy:lod/gl46/quads.frag
for extra in "$@"; do run $extra; done
echo "ALL: $([ $fail = 0 ] && echo PASS || echo FAIL)"
