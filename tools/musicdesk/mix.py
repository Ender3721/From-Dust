"""Comparison, note-only playback, and optional edits against a stereo reference."""
import io
from functools import lru_cache

import numpy as np
from scipy import fft
import soundfile as sf

from .song import Song,SOURCES,Note
from .voices import render_note,RATE

@lru_cache(maxsize=3)
def recording(cue):
    data,rate=sf.read(SOURCES/(cue+'.ogg'),dtype='float32',always_2d=True)
    if rate!=RATE or data.shape[1]!=2:
        raise ValueError('原曲参考必须是 48 kHz 立体声')
    data.setflags(write=False)
    return data

@lru_cache(maxsize=3)
def source_song(cue):
    return Song.original(cue)

def frame(song, pos):
    return int(round(song.secs(pos)*RATE))

@lru_cache(maxsize=192)
def note_filter(pitch,drum):
    f=fft.rfftfreq(4096,1/RATE)
    if drum:
        if pitch in (35,36):
            return np.clip((215-f)/95,0,1).astype('float32')
        if pitch>=42:
            return np.clip((f-4000)/1900,0,1).astype('float32')
        return (.69*np.clip((f-130)/90,0,1)).astype('float32')
    root=440*2**((pitch-69)/12)
    out=np.zeros_like(f)
    for harmonic in range(1,9):
        hz=root*harmonic
        if hz>10500:
            break
        radius=max(10.9,hz*.021)
        strength=(1,.91,.78,.59,.41,.34,.26,.18)[harmonic-1]
        peak=np.exp(-.5*((f-hz)/radius)**4)
        np.maximum(out,peak*strength,out=out)
    return out.astype('float32')


def reduce_notes(audio, removal):
    """Attenuate edited pitches in time/frequency tiles. This cannot isolate perfect stems."""
    hop=512
    size=4096
    first=max(0,min(a for a,*_ in removal)//hop-7)
    last=(max(b for _,b,*_ in removal)+size-1)//hop+6
    w=np.sqrt(np.hanning(size+1)[:-1]).astype('float32')
    result=np.zeros_like(audio)
    # Process in small groups so a full-track timbre change does not need a full-song STFT.
    by_time=sorted(removal,key=lambda r:r[0])
    current=[]
    cursor=0
    for start in range(first,last,96):
        centers=np.arange(start,min(start+96,last))*hop
        while cursor<len(by_time) and by_time[cursor][0]<=centers[-1]+int(.05*RATE):
            current.append(by_time[cursor])
            cursor+=1
        current=[r for r in current if r[1]>=centers[0]-int(.095*RATE)]
        if not current:
            continue
        mask=np.zeros((len(centers),size//2+1),dtype='float32')
        for a,b,pitch,drum,amount in current:
            depth=note_filter(pitch,drum)
            attack=np.clip((centers-a+.046*RATE)/(.035*RATE),0,1)
            tail=np.clip((b-centers+.09*RATE)/(.094*RATE),0,1)
            attenuation=(attack*tail*amount).astype('float32')
            part=attenuation[:,None]*depth
            if amount>0:
                np.maximum(mask,part,out=mask)
            else:
                mask+=part
        take=np.flatnonzero(np.max(abs(mask),axis=1)>.0001)
        if not len(take):
            continue
        sample=centers[take,None]+np.arange(size)-size//2
        window=audio[np.clip(sample,0,len(audio)-1)]*w[None,:,None]
        removed=fft.irfft(fft.rfft(window,axis=1)*np.clip(mask[take,:,None],-.5,1),axis=1)
        removed*=w[None,:,None]*(2*hop/size)
        for x,row in zip(sample[:,0],removed):
            lo=max(x,0)
            hi=min(len(audio),x+size)
            if hi>lo:
                result[lo:hi]+=row[lo-x:hi-x]
    return result

def edited_source(song):
    """Same bar offsets as the editable notes. Short edge ramps prevent clicks at cuts."""
    raw=recording(song.cue)
    if not song.spans:
        return raw
    out=np.zeros((frame(song,song.length),2),dtype=np.float32)
    pos=0
    for a,b in song.spans:
        i,j=frame(song,pos),frame(song,pos+b-a)
        original=frame(song,a)
        length=min(j-i,len(raw)-original)
        if length>0:
            out[i:i+length]=raw[original:original+length]
            fade=min(int(.009*RATE),length//3)
            if fade:
                ramp=np.linspace(0.,1.,fade,dtype='float32')[:,None]
                out[i:i+fade]*=ramp
                out[i+length-fade:i+length]*=ramp[::-1]
        pos+=b-a
    return out


def note_gain(velocity,gain):
    return (velocity/103)**1.23*gain/100

def synth(note,program,gain,frames):
    signal=render_note(program,note.pitch,frames)
    return signal*note_gain(note.velocity,gain)

def preview(program,pitch,velocity=90,edition='original'):
    if edition=='chamber':
        from .chamber import audition
        return audition(program,pitch,velocity)
    signal=render_note(program,pitch,int(RATE*.32))*note_gain(velocity,100)
    return np.repeat(signal[:,None],2,axis=1)

def render(song,solo=-1):
    """Keep the exact master when unedited. A solo always previews just that MIDI track."""
    if song.edition=='chamber':
        from .chamber import render_score
        return render_score(song,solo)
    frames=frame(song,song.length)
    if solo<0 and not any(t.notes and not t.mute and t.gain>0 for t in song.tracks):
        return np.zeros((frames,2),dtype=np.float32)
    ref=source_song(song.cue)
    hybrid=song.mix and solo<0 and song.bpm==ref.bpm
    orig={}
    if hybrid:
        for track in ref.tracks:
            for n in track.notes:
                if song.spans:
                    a,b=song.from_source(n.start),song.from_source(n.end)
                    if b<=a:continue
                    n=Note(a,b-a,n.pitch,n.velocity,n.uid)
                orig[n.uid]=(n,track.program)
    fresh=[]
    changes=[]
    for i,track in enumerate(song.tracks):
        if (solo>=0 and i!=solo) or (solo<0 and (track.mute or track.gain==0)):
            continue
        for n in track.notes:
            anchor=orig.get(n.uid)
            if anchor and anchor[1]==track.program and (anchor[0].start,anchor[0].length,anchor[0].pitch)==(n.start,n.length,n.pitch):
                orig.pop(n.uid)
                diff=1-min(1.5,track.gain/100*(n.velocity/anchor[0].velocity)**1.23)
                if abs(diff)>.0001:
                    changes.append((frame(song,n.start),frame(song,n.end),n.pitch,track.program==128,diff))
            else:
                fresh.append((n,track.program,track.gain))
    out=np.zeros((frames,2),dtype=np.float32)
    if hybrid:
        raw=edited_source(song)
        end=min(frames,len(raw))
        out[:end]=raw[:end]
        for n,program in orig.values():
            if n.start<song.length:
                changes.append((frame(song,n.start),min(frames,frame(song,n.end)),n.pitch,program==128,1.0))
        if changes:
            out-=reduce_notes(out,changes)
    if fresh:
        dry=np.zeros(frames,dtype='float32')
        for note,patch,gain in fresh:
            start=frame(song,note.start)
            voice=synth(note,patch,gain,frame(song,note.length))
            count=min(len(voice),frames-start)
            if count>0:
                dry[start:start+count]+=voice[:count]
        # Short stereo early reflections for the note-only sound.
        dry*=.70 if hybrid else (1.0 if solo>=0 or song.cue=='prepare' else .67)
        if not hybrid and solo<0:
            # Leave headroom when bass, drums and rhythm accents share a downbeat.
            dry=np.tanh(1.3*dry)/1.3
        stop=min(len(dry),round(.015*RATE))
        dry[-stop:]*=np.linspace(1,0,stop)
        out+=dry[:,None]
        if not hybrid:
            for ch,delay,vol in [(0,.019,.11),(1,.028,.12),(1,.048,.07),(0,.066,.065),(1,.083,.04)]:
                gap=round(delay*RATE)
                out[gap:,ch]+=dry[:-gap]*vol
            out[-stop:]*=np.linspace(1,0,stop)[:,None]
    peak=np.max(abs(out))
    if peak>.94:
        out*=.94/peak
    return out

def encode(audio,codec):
    stream=io.BytesIO()
    is_ogg=codec=='ogg'
    with sf.SoundFile(stream,'w',channels=2,samplerate=RATE,
                      format='OGG' if is_ogg else 'WAV',subtype='VORBIS' if is_ogg else 'PCM_16',
                      **({'compression_level':.45} if is_ogg else {})) as file:
        for i in range(0,len(audio),8192):
            file.write(audio[i:i+8192])
    return stream.getvalue()
