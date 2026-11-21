# Track B shader / logic check tools (Linux, no GPU needed)

Used by the cloud session (report §7). Mesa llvmpipe gives a real OpenGL 4.6 core context without a GPU.

```bash
sudo apt-get install -y glslang-tools libegl-dev libgl-dev
gcc -O1 glc.c -o glc -lEGL -lGL
export EGL_PLATFORM=surfaceless MESA_GL_VERSION_OVERRIDE=4.6 MESA_GLSL_VERSION_OVERRIDE=460
./checkall.sh                     # every Track B shader in every variant: llvmpipe + glslangValidator
python3 shc.py -D NAME=VAL stage:voxy:path ...   # one program, preprocessed like ShaderLoader (+ --out file)
```

- `shc.py` preprocesses like `ShaderLoader`/`Shader`: `#version 460 core`, defines after line 1, `#import <voxy:...>` recursive, `printf` stripped.
- llvmpipe has no `GL_KHR_shader_subgroup`: subgroup variants are checked with glslang only (`--glslang-only`).
- `sbtest.c`: runs the SuperBatch compute passes on llvmpipe against a CPU reference. Build it next to `sb_compact.glsl` / `sb_expand.glsl` / `sb_cmds.glsl` produced with `shc.py --out` and the defines at the top of `sbtest.c` (`MAX_RUNS=64`, `CHUNK_QUADS=100`, `MAX_CHUNKS=61`, `FALLBACK_CAP=4000`, `OPAQUE_MAX=4000`, `TEMPORAL_MAX=1000`, `TEMPORAL_OFFSET=5000`).
- A driver can still reject what these accept: this is not a substitute for the AMD / NVIDIA compilers.
