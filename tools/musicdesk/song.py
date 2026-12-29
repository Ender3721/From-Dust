"""Editable arrangement data. One internal unit is a 32nd note, bars are 4/4."""
from dataclasses import dataclass, field
from pathlib import Path
import io
import json

from score_assets import ROOT, NAMES, atomic
import mido

HERE = Path(__file__).resolve().parent
SCORES = HERE / 'scores'
ARRANGED = HERE / 'arranged'
SOURCES = HERE / 'recordings'
WORK = ROOT / 'music-projects'
BEAT = 8
BAR = 32
PPQ = 480
TITLES = ('蓄势', '逆流', '碎星')
SECTIONS = ('准备', '一阶段', '二阶段')
TIMES = ((25, 50, 65), (15, 30, 45), (14, 30, 50))
MARKERS = (
    (('大提琴',1),('弦乐',1),('回落',0)),
    (('钟琴',0),('吉他',2),('鼓组',4)),
    (('高弦',0),('独奏',2),('再现',0)),
)
ARRANGED_MARKERS = (
    ((25,'大提琴',0),(55,'小提琴',4),(70,'回落',0)),
    ((15,'主旋',3),(30,'吉他',6),(45,'合奏',3)),
    ((14,'高弦',0),(30,'独奏',7),(50,'再现',0)),
)
COLORS = ('#69e1c3','#ffc37c','#cba3ff','#81c2ff','#ff8990','#e6d285','#86d9f5','#fea4ce',
          '#b3df88','#e7b4fd','#f0a572','#7c95ec')
MAX_TRACKS = len(COLORS)
INSTRUMENTS = {
    0:'钢琴', 4:'电钢琴', 8:'钢片琴', 9:'钟琴', 10:'八音盒', 11:'颤音琴', 12:'马林巴',
    24:'尼龙吉他', 25:'钢弦吉他', 27:'清音电吉他', 29:'过载电吉他', 30:'失真电吉他',
    32:'低音提琴拨弦', 33:'电贝斯', 38:'合成贝斯', 40:'小提琴', 42:'大提琴',
    45:'弦乐拨奏', 46:'竖琴', 47:'定音鼓', 48:'弦乐组', 49:'柔弦', 56:'小号',
    60:'圆号', 61:'铜管组', 68:'双簧管', 71:'单簧管', 73:'长笛',
    80:'方波', 81:'锯齿波', 88:'氛围合成器', 128:'架子鼓'
}
DRUMS = {35:'底鼓',36:'底鼓',37:'鼓边',38:'军鼓',39:'拍手',40:'军鼓',41:'低嗵鼓',42:'闭镲',
         43:'低嗵鼓',44:'踏镲',45:'中嗵鼓',46:'开镲',47:'中嗵鼓',48:'高嗵鼓',49:'强音镲',
         50:'高嗵鼓',51:'叮叮镲',52:'中国镲',53:'镲铃',54:'铃鼓',55:'碎音镲',57:'强音镲'}
KEYS = 'C C# D D# E F F# G G# A A# B'.split()

def key(pitch, drum=False):
    name = KEYS[pitch % 12]+str(pitch//12-1)
    return DRUMS.get(pitch, name) if drum else name

def duration_label(seconds):
    return '%02d:%02d' % divmod(max(0, int(round(seconds, 5))), 60)

@dataclass(slots=True)
class Note:
    start: int
    length: int
    pitch: int
    velocity: int
    uid: int

    @property
    def end(self):
        return self.start+self.length

    def data(self):
        return [self.start,self.length,self.pitch,self.velocity,self.uid]

@dataclass
class Track:
    name: str
    program: int
    notes: list[Note] = field(default_factory=list)
    gain: int = 100
    mute: bool = False

    def data(self):
        return dict(name=self.name,program=self.program,gain=self.gain,mute=self.mute,
                    notes=[n.data() for n in self.notes])

@dataclass
class Song:
    cue: str
    bpm: int
    tracks: list[Track]
    bars: int=32
    mix: bool=True
    next_id: int=1
    spans: list | None=None
    edition: str='original'

    @property
    def length(self):
        if self.spans is None:
            return BAR*self.bars
        return sum(b-a for a,b in self.spans)

    @property
    def bar_count(self):
        return (self.length+BAR-1)//BAR

    def from_source(self,tick):
        """Position after all cuts. Removed time collapses to the previous seam."""
        if self.spans is None:return tick
        return sum(min(b-a,max(0,tick-a)) for a,b in self.spans)

    def cut(self,start,end):
        """Ripple-edit every track and remember which pieces of the recording remain."""
        if not 0<=start<end<=self.length or end-start==self.length:
            raise ValueError('请选中一段，并至少保留一个音符格的时长。')
        keep=[]
        offset=0
        for a,b in self.spans or [[0,self.length]]:
            left=a+min(b-a,max(0,start-offset))
            right=a+min(b-a,max(0,end-offset))
            if a<left:keep.append([a,left])
            if right<b:keep.append([right,b])
            offset+=b-a
        def moved(t):
            return t-min(end-start,max(0,t-start))
        for lane in self.tracks:
            for n in lane.notes:
                head,tail=moved(n.start),moved(n.end)
                n.start,n.length=head,tail-head
            lane.notes[:]=[n for n in lane.notes if n.length]
        self.spans=keep

    def secs(self, units):
        return units*60/(BEAT*self.bpm)

    def add(self, i, start, length, pitch, velocity):
        n = Note(start,length,pitch,velocity,self.next_id)
        self.next_id += 1
        self.tracks[i].notes.append(n)
        return n

    def encode(self):
        doc=dict(format=1,cue=self.cue,bpm=self.bpm,bars=self.bars,mix=self.mix,
                 next_id=self.next_id,tracks=[t.data() for t in self.tracks])
        if self.spans is not None:doc['spans']=self.spans
        if self.edition!='original':doc['edition']=self.edition
        return (json.dumps(doc,ensure_ascii=False,separators=(',',':'))+'\n').encode('utf8')

    @classmethod
    def decode(cls, data):
        d=json.loads(data)
        if (d.get('format')!=1 or d.get('cue') not in NAMES or not 1<=len(d['tracks'])<=MAX_TRACKS
                or not 50<=d['bpm']<=220 or not 1<=d['bars']<=96):
            raise ValueError('工程版本、速度、长度或轨道数量有误')
        s=cls(d['cue'],int(d['bpm']),[],int(d['bars']),bool(d['mix']),int(d['next_id']))
        s.edition=d.get('edition','original')
        if s.edition not in ('chamber','original') or (s.edition=='chamber' and s.mix):
            raise ValueError('未知乐谱版本或混音方式')
        if 'spans' in d:
            if not d['spans']:raise ValueError('乐谱不能为空')
            last=0
            s.spans=[]
            for a,b in d['spans']:
                if type(a)!=int or type(b)!=int or not last<=a<b<=s.bars*BAR:
                    raise ValueError('保留的时间区间有重叠或越界')
                s.spans.append([a,b])
                last=b
        seen=set()
        for item in d['tracks']:
            t=Track(str(item['name'])[:32],int(item['program']),gain=int(item['gain']),mute=bool(item['mute']))
            if not 0<=t.program<=128 or not 0<=t.gain<=150:
                raise ValueError('音色或音量有误')
            for raw in item['notes']:
                n=Note(*(int(v) for v in raw))
                if (n.start<0 or n.length<1 or n.end>s.length or not 0<=n.pitch<=127
                        or not 1<=n.velocity<=127 or n.uid in seen or not 0<n.uid<s.next_id):
                    raise ValueError('音符位置、音高或编号有误')
                seen.add(n.uid)
                t.notes.append(n)
            s.tracks.append(t)
        if len(seen)>24000:
            raise ValueError('这个小编辑器最多支持 24000 个音符')
        return s

    @classmethod
    def original(cls,cue):
        return cls.decode((SCORES/(cue+'.json')).read_bytes())

    @classmethod
    def arranged(cls,cue):
        return cls.decode((ARRANGED/(cue+'.json')).read_bytes())

    def template(self):
        return self.arranged(self.cue) if self.edition=='chamber' else self.original(self.cue)

    def write(self, path):
        data=self.encode()
        self.decode(data)
        atomic(path,data)

    def midi(self):
        f=mido.MidiFile(type=1,ticks_per_beat=PPQ,charset='utf8')
        head=f.add_track('Meridian')
        if self.edition=='chamber':
            head.append(mido.MetaMessage('text',text='Meridian:chamber'))
            head.append(mido.MetaMessage('text',text='Meridian:cue='+self.cue))
        head.append(mido.MetaMessage('set_tempo',tempo=mido.bpm2tempo(self.bpm)))
        head.append(mido.MetaMessage('time_signature',numerator=4,denominator=4))
        total=self.length*PPQ//BEAT
        head.append(mido.MetaMessage('end_of_track',time=total))
        for i,t in enumerate(self.tracks):
            ch=9 if t.program==128 else i+(i>=9)
            lane=f.add_track(t.name)
            if ch!=9:
                lane.append(mido.Message('program_change',channel=ch,program=t.program))
            lane.append(mido.Message('control_change',channel=ch,control=7,
                                     value=0 if t.mute else min(127,t.gain)))
            events=[]
            for n in t.notes:
                events.append((n.start,1,n.pitch,n.velocity))
                events.append((n.end,0,n.pitch,0))
            at=0
            for pos,on,pitch,vel in sorted(events):
                tick=pos*PPQ//BEAT
                lane.append(mido.Message('note_on' if on else 'note_off',channel=ch,note=pitch,
                                         velocity=vel,time=tick-at))
                at=tick
            lane.append(mido.MetaMessage('end_of_track',time=total-at))
        out=io.BytesIO()
        f.save(file=out)
        return out.getvalue()

def read_midi(path, cue):
    """Import user-authored MIDI into a new note-only document. Never replace an open file."""
    data=Path(path).read_bytes()
    try:
        f=mido.MidiFile(file=io.BytesIO(data),charset='utf8')
    except UnicodeError:
        f=mido.MidiFile(file=io.BytesIO(data),charset='latin1')
    if f.type==2 or f.ticks_per_beat<=0:
        raise ValueError('支持 0 型或 1 型、按拍子计时的 MIDI')
    s=Song(cue,120,[],1,False,100000)
    tempo=None
    end=0
    for tr in f.tracks:
        pos=0
        programs={}
        channels={}
        levels={}
        down={}
        for msg in tr:
            pos+=msg.time
            tick=round(pos*BEAT/f.ticks_per_beat)
            end=max(end,tick)
            if msg.type=='text' and msg.text=='Meridian:chamber':
                s.edition='chamber'
            if msg.type=='text' and msg.text.startswith('Meridian:cue='):
                target=msg.text.removeprefix('Meridian:cue=')
                if target in NAMES:s.cue=target
            if msg.type=='set_tempo':
                if tempo is None:
                    tempo=msg.tempo
                    s.bpm=round(mido.tempo2bpm(tempo))
                elif tempo!=msg.tempo:
                    raise ValueError('请先把 MIDI 设为固定速度')
            if msg.type=='time_signature' and (msg.numerator,msg.denominator)!=(4,4):
                raise ValueError('编辑器使用 4/4 拍，请先转换拍号')
            if msg.type=='program_change':
                programs[msg.channel]=msg.program
            if msg.type=='control_change' and msg.control==7:
                levels[msg.channel]=msg.value
            if msg.type not in ('note_on','note_off'):
                continue
            ch=msg.channel
            if ch not in channels:
                channels[ch]=len(s.tracks)
                patch=128 if ch==9 else programs.get(ch,0)
                gain=levels.get(ch,100)
                s.tracks.append(Track(tr.name or INSTRUMENTS.get(patch,'音轨'),patch,gain=gain or 100,mute=gain==0))
            k=(ch,msg.note)
            if msg.type=='note_on' and msg.velocity:
                down.setdefault(k,[]).append((tick,msg.velocity))
            elif down.get(k):
                st,v=down[k].pop(0)
                s.add(channels[ch],st,max(1,tick-st),msg.note,v)
                end=max(end,st+1)
    if not s.tracks or not any(t.notes for t in s.tracks):
        raise ValueError('MIDI 里没有可导入的音符')
    s.bars=(end+BAR-1)//BAR
    if end%BAR:s.spans=[[0,end]]
    return Song.decode(s.encode())
