#!/usr/bin/env python3
"""Writes assets/af9/sounds/rack_hum.ogg (a quiet looping airflow hum with faint drive ticks; needs numpy and ffmpeg)."""
import numpy as np, subprocess
sr=44100; T=12; n=sr*T
rng=np.random.default_rng(9)
t=np.arange(n)/sr
def shaped(cut_lo, cut_hi, tilt):
    spec=np.fft.rfft(rng.standard_normal(n)); f=np.fft.rfftfreq(n,1/sr); f[0]=1
    g=1/np.power(f,tilt)                      # pink-ish tilt
    g*=1/(1+(f/cut_hi)**4)                    # soft low-pass
    g*=1-1/(1+(f/cut_lo)**2)                  # drop the rumble
    s=np.fft.irfft(spec*g,n); return s/np.abs(s).max()
air=shaped(90,900,0.5)                         # soft airflow, no tone
air2=shaped(300,2500,0.8)*0.25                 # a little air hiss on top
wob=1+0.18*np.sin(2*np.pi*t/T*3+1.1)+0.12*np.sin(2*np.pi*t/T*5+0.3)+0.07*np.sin(2*np.pi*t/T*11)
hum=0.05*np.sin(2*np.pi*100*t)*(1+0.3*np.sin(2*np.pi*t/T*2))+0.02*np.sin(2*np.pi*200*t+0.7)
x=air*wob*0.6+air2*wob*0.5+hum
# faint drive ticks at random places: tiny filtered clicks
for p in rng.uniform(0.3,T-0.3,7):
    i=int(p*sr); L=int(0.012*sr)
    k=rng.standard_normal(L)*np.exp(-np.arange(L)/(L/5)); k=np.convolve(k,np.ones(8)/8,'same')
    x[i:i+L]+=k*rng.uniform(0.04,0.09)
x=x/np.abs(x).max()*0.55
pcm=(x*32767).astype('<i2')
open('/tmp/rack_hum.raw','wb').write(pcm.tobytes())
subprocess.check_call(['ffmpeg','-y','-loglevel','error','-f','s16le','-ar',str(sr),'-ac','1','-i','/tmp/rack_hum.raw','-c:a','libvorbis','-q:a','3','af9-core/src/main/resources/assets/af9/sounds/rack_hum.ogg'])
