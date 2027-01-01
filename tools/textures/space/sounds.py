"""Makes the rocket's sounds from noise and sine waves; nothing is sampled.   usage: sounds.py <assets/ashfall_space/sounds>   (needs ffmpeg)"""
import sys, os, subprocess
import numpy as np
R = 44100; rng = np.random.default_rng(9)

def band(n, lo, hi, tilt=1.0):
    """noise between two frequencies, loops without a seam"""
    f = np.fft.rfftfreq(n, 1 / R); s = (rng.normal(size=f.size) + 1j * rng.normal(size=f.size)) * (f > lo) * (f < hi); s[1:] /= f[1:] ** tilt
    v = np.fft.irfft(s, n); return v / np.abs(v).max()

def out(name, v, peak=.85):
    v = np.tanh(v / np.abs(v).max() * 1.4); v = v / np.abs(v).max() * peak
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 's16le', '-ar', str(R), '-ac', '1', '-i', '-', '-map_metadata', '-1', '-fflags', '+bitexact', '-flags:a', '+bitexact', '-c:a', 'libvorbis', '-q:a', '4', f'{sys.argv[1]}/{name}.ogg'],
                   input=(v * 32767).astype('<i2').tobytes(), check=True)

os.makedirs(sys.argv[1], exist_ok=True)
t = np.arange(int(R * .16)) / R; e = np.minimum(1, t / .004) * np.exp(-t * 16)
out('countdown_beep', (np.sin(2 * np.pi * 880 * t) + .25 * np.sin(2 * np.pi * 1760 * t)) * e, .6)
n = R * 4; flutter = 1 + .35 * band(n, 3, 14, 0) + .25 * band(n, 20, 45, 0)
roar = (band(n, 28, 400, 1.1) + .45 * band(n, 300, 3000, .8) + .3 * band(n, 30, 70, 0)) * flutter; out('rocket_engine', roar)
n = int(R * 2.6); t = np.arange(n) / R
boom = band(n, 24, 160, .9) * np.exp(-t * 1.5) * 1.4 + band(n, 200, 5000, .7) * np.minimum(1, t / .05) * np.exp(-t * 2.2) * .8 + np.sin(2 * np.pi * (70 * t - 9 * t * t)) * np.exp(-t * 4)
out('rocket_ignition', boom * np.minimum(1, t / .01) * np.minimum(1, (t[-1] - t) / .3))
n = int(R * 1.1); t = np.arange(n) / R
thud = np.sin(2 * np.pi * (62 * t - 12 * t * t)) * np.exp(-t * 7) * 1.2 + band(n, 60, 900, .8) * np.exp(-t * 9) + .25 * np.sin(2 * np.pi * 311 * t) * np.exp(-t * 12) + .4 * band(n, 1500, 6000, .3) * np.exp(-np.abs(t - .25) * 14) * .5
out('rocket_touchdown', thud * np.minimum(1, t / .003) * np.minimum(1, (t[-1] - t) / .1))
