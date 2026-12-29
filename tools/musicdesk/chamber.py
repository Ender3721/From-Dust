"""Real-time score renderer. All orchestral voices are isolated, public-domain single notes.
No stereo master or pre-rendered stem is mixed back into the editable score.
"""
from functools import lru_cache
import json
from pathlib import Path

import numpy as np
import soundfile as sf
from scipy import signal, ndimage

from .voices import RATE, render_note

BANK = Path(__file__).with_name('chamber')
R = RATE
PI = np.pi
# Instrument level, stage position (-1 left), and common hall send.
DESK = {
    0:(.096,-.19,.43), 8:(.064,.19,.46), 9:(.073,.1,.34), 46:(.084,.31,.26),
    42:(.106,.08,.35), 40:(.091,-.21,.40), 48:(.095,-.09,.32), 49:(.072,.19,.42),
    60:(.085,.18,.28), 47:(.100,-.08,.17), 33:(.135,0,.04), 38:(.128,0,.05),
    29:(.143,-.21,.107), 30:(.101,.08,.204), 128:(.145,.0,.085)
}

@lru_cache(maxsize=1)
def _samples():
    index = json.loads((BANK/'index.json').read_text(encoding='utf8'))
    pcm,sr = sf.read(BANK/'chamber.ogg',dtype='float32')
    return index,pcm,sr

def _filter(x,f,mode='lowpass',order=2):
    return signal.sosfilt(signal.butter(order,f,btype=mode,fs=R,output='sos'),x).astype('float32')

def _time(size):
    return np.arange(size,dtype='float32') / R

def _env(t,times,values):
    return np.interp(t,times,values).astype('float32')

def _level(x,length=.36):
    y=x[:round(R*length)]
    return x/max(1e-5, np.sqrt(np.mean(y*y)),np.max(abs(x))*.09)

@lru_cache(maxsize=128)
def sample(name,pitch):
    table,pcm,sr=_samples()
    root,start,size,_=min(table[name],key=lambda row:abs(row[0]-pitch))
    speed=1 if name=='drum' else 2.**(np.clip(pitch-root,-24,24)/12)
    step=sr/R*speed
    src=pcm[start:start+size]
    # Resample a single attack, preserving its tuning and dynamics.
    if step>1:src=signal.sosfilt(signal.butter(4,.94/step,output='sos'),src)
    idx=np.arange(0,size-1,step)
    a=np.interp(idx,np.arange(size),src).astype('float32')
    return _level(a,.53 if name in ('strings','violin','soft','cello','bow','horn') else .26)

def voice(name,pitch,count):
    x=sample(name,pitch)
    if count<=len(x):return x[:count]
    if name not in ('cello','bow','strings','violin','soft','horn'):
        return np.pad(x,(0,count-len(x)))
    # Sustain long user-drawn notes without retriggering the initial bow.
    start,end=int(.42*len(x)),int(.86*len(x))
    fade=min(R//7,(end-start)//3)
    cyc=x[start:end].copy()
    w=np.linspace(0,1,fade,dtype='float32')
    cyc[:fade]=cyc[-fade:]*(1-w)+cyc[:fade]*w
    return np.concatenate([x[:end-fade],np.resize(cyc[:-fade],count-end+fade)])

def _strings(patch,pitch,d,tone):
    short=patch==48 and d<.42
    if short:
        y=sample('spic',pitch)
        n=min(len(y),int((d+.23)*R))
        t=_time(n)
        return y[:n]*np.clip((d+.21-t)/.2,0,1)**1.55
    attack=(.113 if d>.47 else .052) if patch in (40,42) else .129
    attack=min(attack,d*.35)
    release=.296 if patch in (40,42) else .42
    n=round((d+release)*R)
    t=_time(n)
    if patch==42:
        y=(voice('cello',pitch,n)*.83+voice('bow',pitch,n)*(.16+.073*tone))
        y=_filter(y,2150+tone*510)
    elif patch==40:
        y=voice('soft',pitch,n)*(.76-.27*tone)+voice('violin',pitch,n)*(.34+.25*tone)
        y+=.16*voice('strings',pitch,n)
        y=_filter(y,3200+tone*480)
    elif patch==60:
        y=_filter(voice('horn',pitch,n),2160+440*tone)
    else:
        y=voice('strings' if pitch>=56 else 'cello',pitch,n)
        if patch==49:y=_filter(y,2380)
    y=_level(y,min(.52,max(.14,d)))
    shape=_env(t,[0,attack,attack+.41*(d-attack),.82*d,d,d+release],[0,.66,1,.96,.74,0])
    return y*shape*np.clip((d+release-t)/release,0,1)**.6

def _keys(patch,pitch,d,tone):
    bell=patch in (8,9)
    tail=1.12 if bell else (.97 if patch==46 else .82)
    n=int(R*(min(4.7,d)+tail))
    t=_time(n)
    if patch==46:
        x=voice('harp',pitch,n)
    elif bell:
        f=440.*2**((pitch-69)/12)
        ph=t*(2*PI*f)
        body=np.sin(ph)+.16*np.sin(ph*2.018)*np.exp(-11*t)+.065*np.sin(ph*3.8)*np.exp(-8*t)
        x=_level(body*np.exp(-2.91*t),.24)*(.64 if patch==8 else .41)
        x+=voice('glock',pitch,n)*(.27 if patch==8 else .59)
        if pitch>=85 and patch==8:
            x+=.39*_level((np.sin(ph*.5)+.21*np.sin(ph*1.003))*np.exp(-2.95*t),.3)
        x=_filter(x,4400)
    else:
        bright=[.07,.17,.39,.72][tone]
        x=(1-bright)*voice('felt',pitch,n)+bright*voice('piano',pitch,n)
        x=_level(_filter(x,2360+tone*1000),.24)
        x*=np.exp(-.25*t)
    x=x*np.clip(t/.0025,0,1)
    return x*np.clip((d+tail-t)/tail,0,1)**2.45

def _bass(pitch,d):
    t=_time(round((d+.115)*R))
    p=t*(2*PI*440*2**((pitch-69)/12))+.075*(1-np.exp(-80*t))
    x=np.sin(p)+.41*np.sin(2*p+.48)*np.exp(-3*t)+.23*np.sin(3*p+.2)*np.exp(-4*t)
    x+=.09*np.sin(p*4)*np.exp(-6*t)
    x=np.tanh(1.49*x)
    return _level(x)*np.clip(t/.006,0,1)*np.exp(-.65*t)*np.clip((d+.115-t)/.115,0,1)**1.7

def _electric(pitch,d,lead,tone):
    # Isolated pick attacks feed a shared overdrive and speaker filter. Rhythm chords
    # are played as root, fifth and octave in quick succession, lead is a single string.
    release=.23 if lead else .094
    n=round((d+release)*R)
    t=_time(n)
    a=voice('pickA' if tone%2 else 'pickB',pitch,n).copy()
    if not lead:
        for interval,offset,weight,name in ((7,.0048,.9,'pickB'),(12,.009,.6,'pickA')):
            m=round(offset*R)
            a[m:]+=voice(name,pitch+interval,n-m)*weight
    elif d>.19:
        # Slow, narrow finger vibrato after the pick attack.
        pos=np.arange(n)+np.sin(t*2*PI*5.4)*np.clip((t-.09)/.19,0,1)*7.6
        a=np.interp(pos,np.arange(n),a).astype('float32')
    punch=_filter(a,145,'highpass')
    a=_filter(a,79,'highpass')+.91*punch
    a=_filter(a,6900)
    if not lead and d<.21:a*=np.exp(-9.2*t)
    pre=np.tanh((1.43 if lead else 1.76)*a+.064)
    y=np.tanh(_filter(pre,95,'highpass')*2.11+.61*_filter(pre,[850,2800],'bandpass'))
    y=_filter(_filter(y,105,'highpass'),4690 if lead else 4500,order=5)
    y+=.91*_filter(y,[2100,3640],'bandpass')+.32*_filter(y,[610,1520],'bandpass')
    y+=.16*_filter(a,[750,5700],'bandpass')*np.exp(-23*t)
    env=np.clip(t/.0018,0,1)*np.clip((d+release-t)/release,0,1)**1.83
    if not lead:env*=np.exp(-t*(4.3 if d<.186 else .73))
    return _level(y)*env

def _drum(k,variant):
    rng=np.random.default_rng(93+k+301*variant)
    if k in (35,36):
        t=_time(int(R*.56))
        x=voice('drum',k,len(t))*.41
        x+=np.sin(2*PI*(52*t+2.81*(1-np.exp(-50*t))))*np.exp(-10*t)*2.02
        x+=1.22*_filter(rng.standard_normal(len(t)),[1200,6700],'bandpass')*np.exp(-117*t)
        return 1.61*_level(x,.103)*np.clip((.55-t)/.12,0,1)
    if k in (38,40,37):
        t=_time(round(R*.66))
        x=voice('drum',37 if k==37 else [38,40][variant%2],len(t))*.74
        x+=1.7*np.sin(2*PI*(182*t+.97*(1-np.exp(-42*t))))*np.exp(-24*t)
        x+=1.04*_filter(rng.standard_normal(len(t)),[1400,10200],'bandpass')*np.exp(-18*t)
        return 1.0*_level(x,.115)*np.clip((.65-t)/.3,0,1)
    if k in (42,44,46):
        tail=.44 if k==46 else .104
        t=_time(round(R*tail))
        x=_filter(rng.standard_normal(len(t)),[6100,15700],'bandpass')
        x+=.11*np.sin(2*PI*(7621+51*variant)*t)
        return x*np.exp((-5.4/tail)*t)*.68
    if k in (49,51,57):
        return sample('drum',k)*(.46 if k!=51 else .24)
    if 41<=k<=50:
        t=_time(round(R*.55))
        f=92*2**((k-41)/12)
        return 1.92*np.sin(2*PI*(t*f+1.13*(1-np.exp(-52*t))))*np.exp(-9*t)+.51*voice('drum',37,len(t))+.39*voice('drum',43,len(t))
    return render_note(128,k,R//6)*8

@lru_cache(maxsize=350)
def _note(patch,pitch,frames,tone):
    d=frames/R
    if patch in (42,40,48,49,60):x=_strings(patch,pitch,d,tone)
    elif patch in (0,46,8,9):x=_keys(patch,pitch,d,tone)
    elif patch in (33,38):x=_bass(pitch,d)
    elif patch in (29,30):x=_electric(pitch,d,patch==30,tone)
    elif patch==128:x=_drum(pitch,tone)
    elif patch==47:x=sample('timp',pitch)
    else:x=render_note(patch,pitch,frames)*10
    return (x*DESK.get(patch,(.091,0,.2))[0]).astype('float32')

def note(patch,pitch,frames,velocity,uid):
    # Limit expensive sustained notes. Long outliers bypass the preview cache.
    tone=uid%2 if patch==128 else min(3,max(0,(velocity-35)//19))
    op=_note if frames<2*R else _note.__wrapped__
    return op(patch,pitch,int(min(30*R,frames)),tone)

@lru_cache(maxsize=2)
def room(ch):
    t=_time(round(R*2.15))
    rng=np.random.default_rng(126+ch*77)
    h=rng.standard_normal(len(t)).astype('float32')
    h=_filter(_filter(h,160,'highpass'),6900)
    h=h*np.exp(-3.14*t)*np.clip((t-.021)/.056,0,1)
    h*=.87/np.sqrt((h*h).sum())
    for i,g in [(17,.21),(32,-.14),(56,.19),(89,.14),(116,.095)]:
        h[int(R*(i+ch*5)*.001)]+=g
    return h

def audition(patch,pitch,velocity):
    x=note(patch,pitch,int(R*.46),velocity,0)*(velocity/101)**1.28
    return np.repeat(x[:,None],2,axis=1)

def render_score(song,solo=-1):
    count=round(song.secs(song.length)*R)
    mix=np.zeros((count,2),dtype='float32')
    hall=np.zeros(count,dtype='float32')
    for i,lane in enumerate(song.tracks):
        if (solo>=0 and solo!=i) or (solo<0 and (lane.mute or not lane.gain)):
            continue
        patch=lane.program
        _,pan,send=DESK.get(patch,(.091,0,.23))
        strip=np.zeros(count,dtype='float32')
        for n in lane.notes:
            at=round(R*song.secs(n.start))
            dur=round(R*song.secs(n.length))
            # A few milliseconds of articulation, fixed to each note across edits.
            offset=((n.uid*73)%19-9)*.00076
            if patch in (40,42,60,48,49):offset-=.022 if patch!=48 else .011
            if patch not in (33,38,128):at=max(0,at+round(offset*R))
            v=(n.velocity/100)**1.32
            wave=note(patch,n.pitch,dur,n.velocity,n.uid)
            m=min(count-at,len(wave))
            if m>0:strip[at:at+m]+=wave[:m]*v
        strip*=lane.gain/100
        hall+=strip*send
        for ch,sign in [(0,-1),(1,1)]:
            mix[:,ch]+=strip*np.float32(np.sqrt(1+sign*pan))
        if patch in (29,30):
            left=round((.013 if patch==29 else .197)*R)
            mix[left:,1 if patch==29 else 0]+=strip[:-left]*(.43 if patch==29 else .16)
    if not mix.any():return mix
    for ch in (0,1):
        mix[:,ch]+=signal.oaconvolve(hall,room(ch))[:count]
    mix=_master(mix,song.cue,solo)
    return mix

def _master(mix,cue,solo):
    for ch in (0,1):
        mix[:,ch]=_filter(mix[:,ch],31,'highpass')
    # Smooth bus compression and a short peak guard, preserving the swells between sections.
    drive={'prepare':1.10,'battle':.73,'finale':.65}[cue] if solo<0 else .92
    mix*=drive
    energy=(mix[:,0]**2+mix[:,1]**2)*.5
    rms=np.sqrt(np.maximum(ndimage.uniform_filter1d(energy,round(.27*R)),1e-10))
    mix*=((1+(rms/.167)**3)**(-.14))[:,None]
    mix=np.tanh(mix*1.24)*.94
    if solo<0:mix*={'prepare':.653,'battle':.757,'finale':.736}[cue]
    for side,amount in ((mix,.008),(mix[::-1],.053)):
        stop=min(len(side),round(R*amount))
        side[:stop]*=np.linspace(0,1,stop,dtype='float32')[:,None]
    return mix.astype('float32')
