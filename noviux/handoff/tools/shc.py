#!/usr/bin/env python3
"""Compile-check noviux shaders the way ShaderLoader/Shader do: '#version 460 core', #import <voxy:...> resolved recursively
(their #version lines dropped), defines injected after line 1, printf(...) statements stripped.
usage: shc.py [-D NAME[=VAL]]... [--glslang-only|--mesa-only] stage:voxy:path [stage:voxy:path ...]   (stages linked into one program)"""
import sys, re, os, subprocess, tempfile
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/assets')
IMP = re.compile(r'#import <(?P<ns>.*):(?P<p>.*)>')
def parse(ns, path):
    out = []
    for line in open(os.path.join(ROOT, ns, 'shaders', path)).read().splitlines():
        if line.startswith('#version'): continue
        if line.startswith('#import'):
            m = IMP.fullmatch(line)
            if not m: raise SystemExit('bad import ' + line)
            out += parse(m['ns'], m['p'])
        else: out.append(line)
    return out
def strip_printf(src):
    res, i = [], 0
    while True:
        j = src.find('printf(', i)
        if j < 0: res.append(src[i:]); break
        if j > 0 and (src[j-1].isalnum() or src[j-1] == '_'): res.append(src[i:j+7]); i = j+7; continue
        res.append(src[i:j]); depth = 0; k = j + 6
        while True:
            c = src[k]
            if c == '(': depth += 1
            elif c == ')':
                depth -= 1
                if depth == 0: break
            k += 1
        k += 1
        while src[k] in ' \t': k += 1
        if src[k] == ';': k += 1
        i = k
    return ''.join(res)
args = sys.argv[1:]; defs = []; stages = []; mode = 'both'; outp = None
while args:
    a = args.pop(0)
    if a == '-D': n = args.pop(0); k, _, v = n.partition('='); defs.append((k, v))
    elif a == '--glslang-only': mode = 'glslang'
    elif a == '--mesa-only': mode = 'mesa'
    elif a == '--out': outp = args.pop(0)
    else: stages.append(a)
defs += [('IS_WINDOWS', '')]
d = tempfile.mkdtemp()
files = []; ok = True
for st in stages:
    stage, ns, path = st.split(':', 2)
    src = '#version 460 core\n' + '\n'.join(parse(ns, path))
    first, rest = src.split('\n', 1)
    src = first + '\n' + ''.join(f'#define {k} {v}\n' for k, v in defs) + rest
    src = strip_printf(src)
    fn = os.path.join(d, os.path.basename(path).replace('.', '_') + '.' + stage)
    open(fn, 'w').write(src); files.append((stage, fn))
    if outp: open(outp, 'w').write(src)
if mode in ('both', 'glslang'):
    for stage, fn in files:
        r = subprocess.run(['glslangValidator', '-S', stage, fn], capture_output=True, text=True)
        if r.returncode: ok = False; print('glslang FAIL', fn, '\n', r.stdout[-3000:])
if mode in ('both', 'mesa'):
    env = dict(os.environ, EGL_PLATFORM='surfaceless', MESA_GL_VERSION_OVERRIDE='4.6', MESA_GLSL_VERSION_OVERRIDE='460')
    r = subprocess.run([os.path.join(os.path.dirname(os.path.abspath(__file__)), 'glc')] + [x for f in files for x in f], capture_output=True, text=True, env=env)
    if r.returncode: ok = False; print('mesa FAIL\n', r.stdout[-3000:], r.stderr[-1000:])
print(('OK   ' if ok else 'FAIL ') + ' '.join(stages) + ' ' + ' '.join(f'-D{k}' + (f'={v}' if v else '') for k, v in defs[:-1]))
sys.exit(0 if ok else 1)
