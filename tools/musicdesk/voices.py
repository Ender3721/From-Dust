"""Play user-editable MIDI notes with the local Windows GM bank or a portable fallback.

The DLS file is read only on the musician's computer. No samples ship with this project.
"""
import os
import struct
from functools import lru_cache
from pathlib import Path

import numpy as np
from scipy.signal import butter, sosfilt
from .song import DRUMS

RATE=48000


def chunks(data):
    offset=0
    while offset+8<=len(data):
        k,size=struct.unpack_from('<4sI',data,offset)
        part=data[offset+8:offset+8+size]
        offset+=8+size+(size&1)
        if k==b'LIST':
            k,part=part[:4],part[4:]
        yield k,part


@lru_cache(maxsize=1)
def local_bank():
    path=Path(os.environ.get('WINDIR','C:/Windows'))/'System32/drivers/gm.dls'
    if not path.is_file():
        return {}
    patches={}
    try:
        data=path.read_bytes()
        if data[:4]!=b'RIFF' or data[8:12]!=b'DLS ':
            return {}
        top=dict(chunks(data[12:]))
        waves=[dict(chunks(w)) for kind,w in chunks(top[b'wvpl']) if kind==b'wave']
        for kind,inst in chunks(top[b'lins']):
            if kind!=b'ins ':
                continue
            ins=dict(chunks(inst))
            count,bank,program=struct.unpack_from('<III',ins[b'insh'])
            if bank==0x80000000 and program==0:
                program=128
            elif bank:
                continue
            regions=[]
            for k,region in chunks(ins[b'lrgn']):
                if k!=b'rgn ':
                    continue
                entry=dict(chunks(region))
                lo,hi=struct.unpack_from('<HH',entry[b'rgnh'])
                wav=waves[struct.unpack_from('<I',entry[b'wlnk'],8)[0]]
                codec,channels,sample_rate=struct.unpack_from('<HHI',wav[b'fmt '])
                if codec!=1 or channels!=1 or struct.unpack_from('<H',wav[b'fmt '],14)[0]!=16:
                    continue
                sample=entry.get(b'wsmp',wav.get(b'wsmp'))
                size,root,cents,_,_,loops=struct.unpack_from('<IHhiII',sample)
                start,length=struct.unpack_from('<II',sample,size+8) if loops else (0,0)
                pcm=np.frombuffer(wav[b'data'],dtype='<i2').astype(np.float32)/32768
                if len(pcm)<2 or start+length>len(pcm):
                    continue
                regions.append((lo,hi,root,cents,start,length,sample_rate,pcm))
            patches[program]=regions
    except (OSError,KeyError,ValueError,IndexError,struct.error):
        return {}
    return patches


def portable_voice(program,pitch,t):
    # Portable oscillator for machines without the Windows instrument bank.
    hz=440*2**((pitch-69)/12)
    phase=2*np.pi*hz*t
    if program==128:
        hiss=np.random.default_rng(pitch).standard_normal(len(t))
        if pitch in (35,36):
            return np.sin(2*np.pi*(51*t+4*(1-np.exp(-24*t))))*np.exp(-18*t)
        decay=8 if pitch in (46,49,51) else 25
        noise=sosfilt(butter(2,3000 if pitch>=42 else 450,btype='high',fs=RATE,output='sos'),hiss)
        return (noise+.25*np.sin(phase))*np.exp(-decay*t)
    if 8<=program<=15:
        return np.sin(phase)+.3*np.sin(phase*2.003)*np.exp(-6*t)+.16*np.sin(phase*3.91)*np.exp(-9*t)
    if program in (40,42,48,49):
        phase+=.12*np.sin(2*np.pi*5*t)
    power=1.7 if program<24 or 64<=program<=79 else 1.18
    signal=np.zeros_like(t)
    for k in range(1,min(16,int(.46*RATE/hz)+1)):
        if program==80 and k%2==0:
            continue
        signal+=np.sin(k*phase)*np.exp(-(k-1)*.08*t)/k**power
    return np.tanh(2*signal) if program in (29,30) else signal


def play_sample(program,pitch,t):
    for lo,hi,root,cents,loop,length,sample_rate,pcm in local_bank().get(program,()):
        if lo<=pitch<=hi:
            ratio=sample_rate*2**((pitch-root+cents*.01)/12)
            if ratio>RATE*1.25:
                pcm=sosfilt(butter(3,min(.99,.91*RATE/ratio),output='sos'),pcm)
            pos=t*ratio
            if length:
                tail=pos>=loop+length
                pos[tail]=loop+(pos[tail]-loop)%length
            return np.interp(pos,np.arange(len(pcm)),pcm,right=0.)
    return portable_voice(program,pitch,t)


@lru_cache(maxsize=200)
def render_note(program,pitch,frames):
    """Return a mono note with a release. Velocity and channel volume are mixed later."""
    percussion=program==128
    pad=program in (40,42,48,49,60,61,88)
    pluck=program<16 or program in (24,25,27,32,33,45,46)
    release=.16 if pad else .19 if pluck else .075
    frames=min(frames, RATE*60)
    sustain=frames/RATE
    duration=max(.5,sustain) if percussion else sustain+release
    if percussion and pitch in (46,49,51,57):
        duration=1.3
    t=np.arange(round(duration*RATE))/RATE
    if not len(t):
        return np.zeros(1,dtype='float32')
    samples=play_sample(program,pitch,t)
    attack=(min(.045,sustain*.19) if pad else .003 if not percussion else .0009)
    shape=np.minimum(t/max(attack,.0003),1)
    if not percussion:
        shape*=np.clip((sustain+release-t)/release,0,1)**1.55
        if pluck:
            shape*=np.exp(-t*(5.3 if program in (45,8,9,10) else 1.55))
        if pad:
            shape*=1+.028*np.sin(t*2*np.pi*5.3)
    else:
        shape*=np.clip((duration-t)/.012,0,1)
    signal=samples*shape
    rms=np.sqrt(np.mean(signal[:RATE//3]**2))
    ratio=.108 if percussion else .091 if pluck else .073
    level=min(.47/max(.0001,abs(signal).max()),ratio/max(.0001,rms))
    return (signal*level).astype('float32')
