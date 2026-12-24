#!/usr/bin/env python3
"""Writes the GPU kernel of the sea floors (novigen/gpu/ocean.cl) from NovigenOcean.java, so the two can not drift apart. Run it after every change to that file;
GpuHeightTileParityTest compares the results."""
import re
from pathlib import Path

NOVIGEN = Path(__file__).resolve().parent.parent / "novigen/src/main"
java = (NOVIGEN / "java/novigen/worldgen/NovigenOcean.java").read_text(encoding="utf-8")
head, body = java.split("    // kernel: from here on ocean.cl is a translation of this file\n")

out = ["// Written by tools/ocean_cl.py from NovigenOcean.java: change that file and run the script. Concatenated after terrain_parts.cl.\n"]
for name, value in re.findall(r"(\w+_FROM|BLEND) = (-?[\d.]+f)", head):
    out.append(f"#define {'NOV_OCEAN_BLEND' if name == 'BLEND' else 'NOV_' + name} ({value})")
for name, values in re.findall(r"float\[\] (\w+) = \{(.*?)\};", head):
    out.append(f"__constant float NOV_OCEAN_{name}[6] = {{{values}}};")

body = body.rstrip().removesuffix("}")  # the end of the class
body = re.sub(r"\n    /\*\*.*?\*/", "", body, flags=re.S)
body = re.sub(r"^    ", "", body, flags=re.M)
own = re.findall(r"^(?:private )?static float (\w+)\(", body, flags=re.M)
# definitions first: a kernel function has to stand before its first use
body = re.sub(r"^(?:private )?static float (\w+)\(", r"static inline float \1(", body, flags=re.M)
parts = re.split(r"(?=^static inline float )", body, flags=re.M)
parts = [p for p in parts if not p.startswith("static inline float depth(")] + [p for p in parts if p.startswith("static inline float depth(")]
body = "".join(parts)
body = body.replace("NoiseGenerator n, ", "NP, ").replace("n.noise2(", "NZ(")
for name in own:
    body = re.sub(rf"(?<![\w.]){name}\((?!NP)n?(, )?", lambda m: f"nov_ocean_{name}(" + ("NA, " if m.group(1) else ""), body)
    body = body.replace(f"inline float {name}(NP", f"inline float nov_ocean_{name}(NP").replace(f"inline float {name}(", f"inline float nov_ocean_{name}(")
body = re.sub(r"(?<!\w)(smooth|smoother)\(", r"nov_\1(", body)
body = re.sub(r"(?<!\w)lerp\(", "nov_tlerp(", body)
for a, b in {"Math.max": "fmax", "Math.min": "fmin", "Math.abs": "fabs", "(float) Math.sqrt(dx * dx + dz * dz)": "(float) sqrt((double) (dx * dx + dz * dz))", "Math.floor": "floor"}.items():
    body = body.replace(a, b)
body = re.sub(r"(?<!\w)(BLEND|SHELF|DEEP|BASIN)(?!\w)", r"NOV_OCEAN_\1", body)
body = re.sub(r"(?<!\w)(\w+_FROM)(?!\w)", r"NOV_\1", body)
for left in ("Math.", "n.noise", "NovigenTerrain"):
    assert left not in body, left

(NOVIGEN / "resources/novigen/gpu/ocean.cl").write_text("\n".join(out) + "\n\n" + re.sub(r"\n{3,}", "\n\n", body).strip() + "\n", encoding="utf-8", newline="\n")
