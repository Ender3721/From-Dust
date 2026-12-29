"""A small desktop MIDI editor. It has no game hooks and never touches saves."""
from pathlib import Path
from datetime import datetime
import json
from PyQt5 import QtCore as C, QtGui as G, QtWidgets as W
from score_assets import ROOT, ASSETS, NAMES, PACK, installed_pack, atomic, Score
from . import song as data
from .song import Song, Track, BAR, BEAT, INSTRUMENTS, TITLES, SECTIONS, COLORS, TIMES, key
from .roll import Roll, Overview, clamp
from .transport import Transport
from .mix import render,edited_source,preview,encode

Qt=C.Qt

STYLE="""
QWidget { color:#e6eff0; background:#0d171e; font:13px "Microsoft YaHei UI"; }
QLabel { background:transparent; }
QLabel#brand { font-size:21px; font-weight:700; color:#f0f3ed; }
QLabel#time { font:15px "Consolas"; color:#f5ce91; }
QLabel#muted { color:#94aab5; font-size:12px; }
QLabel#small { color:#bed0d5; font-weight:600; font-size:12px; }
QFrame#card, QWidget#card {background:#14232c; border-radius:6px;}
QFrame#line {background:#2b3c45; }
QPushButton,QToolButton,QComboBox,QSpinBox {
 background:#1c2d37; border:1px solid #2f444d; border-radius:5px; padding:5px 10px; min-height:19px;
}
QPushButton:hover,QToolButton:hover,QComboBox:hover,QSpinBox:hover {background:#283e49; border-color:#598294;}
QPushButton:pressed {background:#11202a;}
QPushButton:disabled {color:#617781; border-color:#22343e; background:#16262e;}
QPushButton:checked {background:#264944; color:#83f0d4; border-color:#558f80;}
QPushButton#primary {background:#6ae0c2; border-color:#6ae0c2; color:#102225; font-weight:600;}
QPushButton#primary:hover {background:#99f2da;}
QPushButton#mini {font:12px "Microsoft YaHei UI"; min-height:17px; padding:3px 7px; }
QPushButton#tag {font:13px "Microsoft YaHei UI"; min-height:19px; padding:5px 12px; }
QPushButton#tag:checked {color:#93f2d9;background:#203e3d;border-color:#538e80;font-weight:600;}
QComboBox { padding-right:22px; }
QComboBox::drop-down {width:19px; border:0;}
QComboBox::down-arrow {image:none;}
QSpinBox::up-button,QSpinBox::down-button { width:16px;border:none;background:#263d49;}
QSpinBox::up-button:hover,QSpinBox::down-button:hover {background:#365867;}
QSpinBox::up-arrow,QSpinBox::down-arrow {image:none;}
QComboBox QAbstractItemView,QMenu {background:#1b303a; selection-background-color:#2f665d; outline:none; padding:4px;}
QMenu::item {padding:6px 30px 6px 12px;}
QMenu::item:selected {background:#30524f;}
QSlider {background:transparent;}
QSlider::groove:horizontal {height:5px;background:#344952;border-radius:2px;}
QSlider::handle:horizontal {width:11px;margin:-4px 0;background:#fcf7e5;border-radius:5px;}
QSlider::sub-page:horizontal {background:#69e1c3;border-radius:2px;}
QScrollBar { background:#0e1b23;border:0; margin:0;}
QScrollBar:vertical { width:11px; }
QScrollBar:horizontal { height:11px; }
QScrollBar::handle { background:#405965; border-radius:4px; min-width:15px; min-height:15px; margin:2px;}
QScrollBar::handle:hover {background:#6c969a;}
QScrollBar::add-line,QScrollBar::sub-line { width:0; height:0; }
QScrollBar::add-page,QScrollBar::sub-page { background:transparent; }
QToolTip {color:#f2f5f4;background:#233640;border:1px solid #608890;padding:6px;}
QLineEdit {background:#162730;border:1px solid #496471;padding:5px;}
"""

def btn(text,action,style='',tip='',check=False):
    x=W.QPushButton(text)
    x.setObjectName(style)
    x.setCursor(Qt.PointingHandCursor)
    x.setCheckable(check)
    x.setFocusPolicy(Qt.NoFocus)
    if tip:x.setToolTip(tip)
    x.clicked.connect(lambda state=False:action())
    return x

def caption(text,style='muted'):
    x=W.QLabel(text)
    x.setObjectName(style)
    return x

def row(layout,spacing=7):
    r=W.QHBoxLayout()
    r.setSpacing(spacing)
    layout.addLayout(r)
    return r

def line(layout):
    rule=W.QFrame()
    rule.setObjectName('line')
    rule.setFixedHeight(1)
    layout.addWidget(rule)

class Selector(W.QComboBox):
    """Visible chevron even when the desktop's dark theme omits Qt arrows."""
    def paintEvent(self,event):
        super().paintEvent(event)
        p=G.QPainter(self)
        p.setRenderHint(G.QPainter.Antialiasing)
        x,y=self.width()-13,self.height()//2
        p.setPen(G.QPen(G.QColor('#adccc8'),1.6))
        p.drawPolyline(G.QPolygon([C.QPoint(x-4,y-2),C.QPoint(x,y+2),C.QPoint(x+4,y-2)]))
    def wheelEvent(self,e):
        e.ignore()


class Counter(W.QSpinBox):
    def paintEvent(self,event):
        super().paintEvent(event)
        p=G.QPainter(self)
        x,y=self.width()-8,self.height()//2
        p.setPen(G.QColor('#c2dbdf'))
        p.drawLine(x-3,y-6,x+3,y-6)
        p.drawLine(x,y-9,x,y-3)
        p.drawLine(x-3,y+6,x+3,y+6)
    def wheelEvent(self,e):
        if self.hasFocus():super().wheelEvent(e)
        else:e.ignore()


class Mark(W.QWidget):
    def __init__(self):
        super().__init__()
        self.setFixedSize(31,31)
    def paintEvent(self,e):
        p=G.QPainter(self)
        for i,h in enumerate((9,20,28,15,7)):
            p.fillRect(1+i*6,(31-h)//2,4,h,G.QColor('#ffc676' if i==2 else '#69e1c3'))


class Lane(W.QWidget):
    def __init__(self,desk,idx):
        super().__init__()
        self.desk=desk
        self.idx=idx
        self.setFixedHeight(53)
        self.setCursor(Qt.PointingHandCursor)
        self.mute=btn('M',lambda:desk.mute(idx),'mini','静音这条轨道',True)
        self.solo=btn('S',lambda:desk.isolate(idx),'mini','仅试听这条轨道的音符',True)
        r=W.QHBoxLayout(self)
        r.setContentsMargins(6,0,8,0)
        r.setSpacing(4)
        r.addStretch()
        for b in (self.mute,self.solo):
            b.setFixedSize(27,26)
            r.addWidget(b)

    def sync(self):
        t=self.desk.song.tracks[self.idx]
        self.mute.setChecked(t.mute)
        self.solo.setChecked(self.desk.solo==self.idx)
        self.update()

    def paintEvent(self,e):
        from .roll import label
        d=self.desk
        if self.idx>=len(d.song.tracks):return
        t=d.song.tracks[self.idx]
        p=G.QPainter(self)
        color=COLORS[self.idx]
        sel=d.active==self.idx
        bg=G.QColor(color)
        bg.setAlpha(32 if sel else 8)
        p.fillRect(self.rect(),bg)
        p.fillRect(0,0,3,self.height(),G.QColor(color))
        w=self.width()-85
        name=self.fontMetrics().elidedText(t.name,Qt.ElideRight,w)
        label(p,C.QRect(13,5,w,22),name,color if sel else '#d4e0e5',14,Qt.AlignLeft|Qt.AlignVCenter,True)
        sound=INSTRUMENTS.get(t.program,'GM '+str(t.program+1))
        label(p,C.QRect(13,27,w,20),f'{sound}  ·  {len(t.notes)}','#9cafbb',11,Qt.AlignLeft|Qt.AlignVCenter)

    def mousePressEvent(self,e):
        self.desk.choose_track(self.idx)
    def mouseDoubleClickEvent(self,e):
        self.desk.rename()


class Studio(W.QWidget):
    def __init__(self,work=data.WORK,assets=ASSETS,backup=None,*,initial='chamber'):
        super().__init__()
        self.work=Path(work)
        self.assets=Path(assets)
        self.backup=Path(backup or ROOT/'.music-backups')
        self.documents={}
        self.saved={}
        self.histories={}
        self.variants={}
        self.status_before=''
        self.active=0
        self.solo=-1
        self.index=0
        self.pos=0.
        self.ab=None
        self.grid=2
        self.width_units=4
        self.last_velocity=83
        self.cache=None
        self.pending_gain=None
        self.in_sync=False
        self.audio=Transport(self)
        self.audio.position.connect(self.update_pos)
        self.audio.ended.connect(self.finished)
        self.audio.error.connect(self.say)
        for cue in NAMES:
            f=self.project_file(cue)
            first=Song.arranged if initial=='chamber' else Song.original
            orig=f.read_bytes() if f.is_file() else first(cue).encode()
            try:
                doc=Song.decode(orig)
                if doc.cue!=cue:raise ValueError('文件所属曲目不符')
            except Exception:
                doc=first(cue)
                self.status_before='一个本地工程无法读取，已打开原谱。再次保存前会保留旧文件。'
            self.documents[cue]=doc
            self.saved[cue]=orig
            self.histories[cue]=([],[])
        self.setWindowTitle('星钟乐谱  ·  寸土工坊')
        self.setStyleSheet(STYLE)
        self.setMinimumSize(1000,600)
        self.resize(1330,810)
        self.build_layout()
        self.switch(0)
        for seq,op in [('Ctrl+Delete',self.delete_time),('Space',self.toggle),('Ctrl+Z',self.undo),('Ctrl+Shift+Z',self.redo),('Ctrl+Y',self.redo),
                       ('Ctrl+S',self.save),('Ctrl+O',self.open_file),('Ctrl+E',self.export_midi),
                       ('Home',self.rewind),('F1',self.help)]:
            W.QShortcut(G.QKeySequence(seq),self,op)
        self.say(self.status_before or '左键画音符，拖动改位置，拉右端改时长，右键删除。  Shift 框选  ·  空格播放')
        self.roll.setFocus()

    @property
    def cue(self):return NAMES[self.index]
    @property
    def song(self):return self.documents[self.cue]
    @property
    def track(self):return self.song.tracks[self.active]
    @property
    def playing(self):return self.audio.transport
    @property
    def undo_list(self):return self.histories[self.cue][0]
    @property
    def redo_list(self):return self.histories[self.cue][1]

    def project_file(self,cue):
        return self.work/(cue+'.json')

    def build_layout(self):
        outer=W.QVBoxLayout(self)
        outer.setContentsMargins(17,14,17,12)
        outer.setSpacing(11)
        title=row(outer,8)
        title.addWidget(Mark())
        title.addWidget(caption('星钟乐谱','brand'))
        title.addSpacing(12)
        self.tabs=[]
        for i in range(3):
            b=btn('',lambda n=i:self.switch(n),'tag',check=True)
            title.addWidget(b)
            self.tabs.append(b)
        title.addStretch()
        for text,op in [('打开',self.open_file),('保存',self.save),('导出',self.export_menu),('换曲与音量',self.open_mixer)]:
            title.addWidget(btn(text,op))
        title.addWidget(btn('应用到模组',self.apply_dialog,'primary'))
        line(outer)
        controls=row(outer,7)
        self.play=btn('播放',self.toggle,'primary','播放或暂停  ·  空格')
        self.play.setFixedWidth(74)
        controls.addWidget(self.play)
        controls.addWidget(btn('从头',self.rewind,tip='移到开头  ·  Home'))
        self.loop=btn('循环',self.loop_changed,tip='在小节尺上拖动选择循环区间，右键清除',check=True)
        self.loop.setChecked(True)
        controls.addWidget(self.loop)
        self.clock_label=caption('00:00 / 01:20','time')
        self.clock_label.setMinimumWidth(123)
        controls.addWidget(self.clock_label)
        controls.addSpacing(4)
        self.ab_btn=btn('原曲对照',self.compare,tip='切换到未改动的原始录音。再按一次回到编辑版。',check=True)
        controls.addWidget(self.ab_btn)
        self.sound_mode=Selector()
        self.sound_mode.addItems(['保留原声','纯乐谱','重编版'])
        self.sound_mode.setToolTip('重编版用新分轨独立演奏。「保留原声」和「纯乐谱」切到旧谱。只想听旧录音请点「原曲对照」。')
        self.sound_mode.activated.connect(self.mode_changed)
        controls.addWidget(self.sound_mode)
        controls.addStretch()
        controls.addWidget(caption('速度'))
        self.bpm=Counter()
        self.bpm.setRange(50,220)
        self.bpm.setSuffix(' BPM')
        self.bpm.setKeyboardTracking(False)
        self.bpm.setFixedWidth(103)
        self.bpm.valueChanged.connect(self.tempo_changed)
        controls.addWidget(self.bpm)
        controls.addWidget(caption('网格'))
        self.snap=Selector()
        self.snap.addItems(['1/4','1/8','1/16','1/32'])
        self.snap.setCurrentIndex(2)
        self.snap.activated.connect(self.set_grid)
        controls.addWidget(self.snap)
        controls.addWidget(btn('帮助',self.help,tip='快捷键  ·  F1'))
        body=W.QHBoxLayout()
        outer.addLayout(body,1)
        body.setSpacing(12)
        side=W.QFrame()
        side.setObjectName('card')
        side.setFixedWidth(224)
        body.addWidget(side)
        left=W.QVBoxLayout(side)
        left.setContentsMargins(10,11,10,13)
        left.setSpacing(7)
        add=row(left)
        add.addWidget(caption('音轨','small'))
        add.addStretch()
        self.plus=btn('＋ 添加',self.add_track,'mini')
        add.addWidget(self.plus)
        scroller=W.QScrollArea()
        scroller.setFrameShape(W.QFrame.NoFrame)
        scroller.setWidgetResizable(True)
        scroller.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        layer=W.QWidget()
        scroller.setWidget(layer)
        tracks=W.QVBoxLayout(layer)
        tracks.setContentsMargins(0,0,0,0)
        tracks.setSpacing(4)
        self.lanes=[]
        for i in range(data.MAX_TRACKS):
            lane=Lane(self,i)
            self.lanes.append(lane)
            tracks.addWidget(lane)
        tracks.addStretch()
        self.scroller=scroller
        left.addWidget(scroller,1)
        line(left)
        selected=row(left)
        selected.addWidget(caption('当前音色','small'))
        selected.addStretch()
        selected.addWidget(btn('改名',self.rename,'mini'))
        selected.addWidget(btn('删轨',self.delete_track,'mini'))
        self.instrument=Selector()
        self.instrument.activated.connect(self.program_changed)
        self.instrument.setSizeAdjustPolicy(W.QComboBox.AdjustToMinimumContentsLengthWithIcon)
        left.addWidget(self.instrument)
        gain=row(left)
        gain.addWidget(caption('音量'))
        self.gain=W.QSlider(Qt.Horizontal)
        self.gain.setRange(0,150)
        self.gain.setFocusPolicy(Qt.NoFocus)
        self.gain.valueChanged.connect(self.gain_changed)
        self.gain.sliderReleased.connect(self.gain_end)
        gain.addWidget(self.gain)
        self.gain_label=caption('100%','small')
        self.gain_label.setFixedWidth(39)
        gain.addWidget(self.gain_label)
        left.addWidget(caption('M 静音   ·   S 单独试听乐谱'))
        right=W.QVBoxLayout()
        right.setSpacing(8)
        body.addLayout(right,1)
        self.map=Overview(self)
        right.addWidget(self.map)
        tool=row(right)
        self.revert=btn('撤销',self.undo,'mini','Ctrl+Z')
        self.again=btn('重做',self.redo,'mini','Ctrl+Y')
        tool.addWidget(self.revert)
        tool.addWidget(self.again)
        self.cut_btn=btn('按小节剪',self.delete_time,'mini','拖选上方小节尺再剪，或直接输入起止小节。会剪所有音轨和原声，后面自动前移。')
        tool.addWidget(self.cut_btn)
        self.separate=btn('拆到新轨',self.split_selection,'mini','保留位置，把选中的几个音移到新音轨，再单独换乐器')
        tool.addWidget(self.separate)
        self.ghost=btn('其他轨',self.refresh,'mini','显示其余旋律轨的淡色轮廓',True)
        self.ghost.setChecked(True)
        tool.addWidget(self.ghost)
        self.shortcuts=[]
        tool.addSpacing(4)
        tool.addWidget(caption('定位'))
        for i in range(3):
            b=btn('',lambda j=i:self.go_time(j),'mini')
            self.shortcuts.append(b)
            tool.addWidget(b)
        tool.addStretch()
        self.roll=Roll(self)
        tool.addWidget(btn('−',lambda:self.roll.zoom(1/1.23),'mini','缩小  ·  Ctrl + 滚轮'))
        tool.addWidget(btn('＋',lambda:self.roll.zoom(1.23),'mini','放大  ·  Ctrl + 滚轮'))
        tool.addWidget(btn('居中',self.roll.center_note,'mini'))
        right.addWidget(self.roll,1)
        foot=row(outer)
        self.status=caption('')
        self.status.setSizePolicy(W.QSizePolicy.Ignored,W.QSizePolicy.Preferred)
        self.status.setTextFormat(Qt.PlainText)
        foot.addWidget(self.status,1)
        self.details=caption('','small')
        foot.addWidget(self.details)
        self.adjust_vel=Counter()
        self.adjust_vel.setRange(1,127)
        self.adjust_vel.setPrefix('力度  ')
        self.adjust_vel.setFixedWidth(102)
        self.adjust_vel.setKeyboardTracking(False)
        self.adjust_vel.valueChanged.connect(self.velocity_changed)
        foot.addWidget(self.adjust_vel)
        foot.addWidget(btn('还原原谱',self.reset_song,'mini'))

    def say(self,text):
        self.status.setText(text)
        self.status.setToolTip(text)

    def clock(self,pos):
        return data.duration_label(self.song.secs(pos))

    def update_time(self):
        self.clock_label.setText(self.clock(self.pos)+' / '+self.clock(self.song.length))
        self.play.setText('暂停' if self.playing else '播放')
        self.roll.update()
        self.map.update()

    def sync(self):
        self.in_sync=True
        self.bpm.setValue(self.song.bpm)
        self.sound_mode.setCurrentIndex(2 if self.song.edition=='chamber' else 0 if self.song.mix else 1)
        self.plus.setEnabled(len(self.song.tracks)<data.MAX_TRACKS)
        for i,lane in enumerate(self.lanes):
            on=i<len(self.song.tracks)
            lane.setVisible(on)
            if on:lane.sync()
        for i,b in enumerate(self.shortcuts):
            _,label,_=self.marker_info(i)
            pos=self.marker(i)
            b.setText(self.clock(pos)+('  '+label if self.song.next_id<100000 else ''))
            b.setToolTip('定位到'+self.clock(pos)+' 并选中相邻音符')
            b.setEnabled(pos<self.song.length)
        self.instrument.clear()
        for k,v in INSTRUMENTS.items():
            self.instrument.addItem(v,k)
        if self.track.program not in INSTRUMENTS:
            self.instrument.addItem('GM '+str(self.track.program+1),self.track.program)
        self.instrument.setCurrentIndex(self.instrument.findData(self.track.program))
        self.gain.setValue(self.track.gain)
        self.gain_label.setText(str(self.track.gain)+'%')
        self.map.invalidate()
        self.roll.bounds()
        self.in_sync=False
        self.refresh()
        self.tab_labels()
        self.update_time()

    def tab_labels(self):
        for i,b in enumerate(self.tabs):
            cue=NAMES[i]
            mark=' •' if self.documents[cue].encode()!=self.saved[cue] else ''
            b.setText(f'{SECTIONS[i]}  {TITLES[i]}{mark}')
            b.setChecked(i==self.index)
        self.setWindowTitle(TITLES[self.index]+'  ·  星钟乐谱  /  寸土工坊')
        self.revert.setEnabled(bool(self.undo_list))
        self.again.setEnabled(bool(self.redo_list))

    def refresh(self):
        group=self.roll.selection()
        self.cut_btn.setText('剪掉选段' if self.ab else '按小节剪')
        self.cut_btn.setStyleSheet('QPushButton {background:#fac478;color:#132029;font-weight:600;}' if self.ab else '')
        self.separate.setEnabled(bool(group) and len(self.song.tracks)<data.MAX_TRACKS)
        if len(group)==1:
            n=group[0]
            pos=f'{n.start//BAR+1}.{n.start%BAR//BEAT+1}'
            text=f'{key(n.pitch,self.track.program==128)}    {pos}    长 {n.length/BEAT:g} 拍'
        elif group:text=f'选中 {len(group)} 个音符'
        elif self.ab:
            a,b=self.ab
            bars=f'第 {a//BAR+1}–{b//BAR} 小节  ' if not (a%BAR or b%BAR) else ''
            text=f'{bars}{self.clock(a)} – {self.clock(b)}'
        else:text=f'{self.song.bar_count} 小节  ·  {len(self.track.notes)} 个音符'
        self.details.setText(text)
        self.adjust_vel.blockSignals(True)
        self.adjust_vel.setValue(group[0].velocity if group else self.last_velocity)
        self.adjust_vel.blockSignals(False)
        self.roll.update()

    def showEvent(self,e):
        super().showEvent(e)
        C.QTimer.singleShot(0,self.roll.center_note)

    def switch(self,i):
        self.pause()
        self.index=i
        self.active=0
        self.ab=None
        self.solo=-1
        self.pos=0
        self.cache=None
        self.ab_btn.setChecked(False)
        self.roll.clear()
        self.roll.hbar.setValue(0)
        self.sync()
        self.roll.center_note()
        self.scroller.ensureWidgetVisible(self.lanes[0])
        self.roll.setFocus()
        self.say('点击上方缩略图定位。拖动小节尺可循环一段，右键小节尺清除。')

    def choose_track(self,i):
        if i<0 or i>=len(self.song.tracks):return
        self.active=i
        self.roll.clear()
        self.sync()
        self.roll.center_note()
        self.roll.setFocus()
        self.scroller.ensureWidgetVisible(self.lanes[i],4,4)
        self.say('点左边琴键试听音色。改音色作用于本轨，点 S 可以单独听。')

    def invalidate(self):
        replay=self.playing
        if replay:self.audio.stop()
        self.cache=None
        self.ab_btn.setChecked(False)
        self.sync()
        if replay:self.start()

    def changed(self,before):
        if before!=self.song.encode():
            self.undo_list.append(before)
            if len(self.undo_list)>100:self.undo_list.pop(0)
            self.redo_list.clear()
            self.invalidate()
        self.roll.setFocus()

    def replace_state(self,state):
        self.documents[self.cue]=Song.decode(state)
        self.active=min(self.active,len(self.song.tracks)-1)
        self.solo=-1
        self.roll.clear()
        if self.ab and self.ab[1]>self.song.length:self.ab=None
        self.pos=clamp(self.pos,0,self.song.length)
        self.invalidate()
        self.roll.setFocus()

    def undo(self):
        if not self.undo_list:return
        self.redo_list.append(self.song.encode())
        self.replace_state(self.undo_list.pop())
        self.say('已撤销    Ctrl+Y 重做')

    def redo(self):
        if not self.redo_list:return
        self.undo_list.append(self.song.encode())
        self.replace_state(self.redo_list.pop())
        self.say('已重做')

    def rename(self):
        new,ok=W.QInputDialog.getText(self,'轨道名称','名称',text=self.track.name)
        if not ok or not new.strip():return
        old=self.song.encode()
        self.track.name=new.strip()[:30]
        self.changed(old)

    def mute(self,i):
        old=self.song.encode()
        self.song.tracks[i].mute=not self.song.tracks[i].mute
        if self.solo==i:self.solo=-1
        self.changed(old)
        if self.song.mix:
            self.say('原声混合可能留有其他乐器的泛音。要完全静音，选择「纯乐谱」。')

    def isolate(self,i):
        self.solo=-1 if self.solo==i else i
        self.choose_track(i)
        if self.solo==i and self.track.notes and not self.ab:
            if not any(n.end>self.pos and n.start<self.pos+2*BEAT for n in self.track.notes):
                later=[n.start for n in self.track.notes if n.start>=self.pos]
                self.pos=min(later) if later else min(n.start for n in self.track.notes)
                self.roll.jump(self.pos)
        self.invalidate()
        self.say('正在单独试听本轨乐谱。再点 S 恢复，导出时会按整首曲目的静音设置处理。'
                 if self.solo>=0 else '已恢复混音。')

    def add_track(self):
        if len(self.song.tracks)>=data.MAX_TRACKS:return
        before=self.song.encode()
        self.song.tracks.append(Track('新音轨 '+str(len(self.song.tracks)+1),0))
        self.changed(before)
        self.choose_track(len(self.song.tracks)-1)

    def split_selection(self):
        group=self.roll.selection()
        if not group or len(self.song.tracks)>=data.MAX_TRACKS:return
        old=self.song.encode()
        self.track.notes[:]=[n for n in self.track.notes if n.uid not in self.roll.selected]
        self.song.tracks.append(Track('选段 '+str(len(self.song.tracks)+1),self.track.program,group,self.track.gain))
        self.solo=-1
        self.active=len(self.song.tracks)-1
        self.changed(old)
        self.scroller.ensureWidgetVisible(self.lanes[self.active],4,4)
        self.say('已把选段移到新音轨。现在换乐器只会影响选中的音。')

    def delete_track(self):
        if len(self.song.tracks)<=1:
            self.say('至少保留一轨。按 Ctrl+A 后按 Delete 可清空本轨。')
            return
        if self.track.notes and W.QMessageBox.question(self,'删除音轨','删除「'+self.track.name+'」及其音符？')!=W.QMessageBox.Yes:
            return
        before=self.song.encode()
        del self.song.tracks[self.active]
        self.solo=-1
        self.active=min(self.active,len(self.song.tracks)-1)
        self.roll.clear()
        self.changed(before)
        self.choose_track(self.active)

    def program_changed(self,index):
        if self.in_sync or index<0:return
        old=self.song.encode()
        self.track.program=self.instrument.itemData(index)
        self.changed(old)
        if not self.playing:
            self.listen(38 if self.track.program==128 else
                        self.track.notes[0].pitch if self.track.notes else 65, 80)

    def velocity_changed(self,v):
        if self.in_sync:return
        self.last_velocity=v
        old=self.song.encode()
        for n in self.roll.selection():n.velocity=v
        self.changed(old)

    def gain_changed(self,v):
        if self.in_sync:return
        if self.pending_gain is None:self.pending_gain=self.song.encode()
        self.track.gain=v
        self.gain_label.setText(str(v)+'%')
        if not self.gain.isSliderDown():self.gain_end()

    def gain_end(self):
        old=self.pending_gain
        self.pending_gain=None
        if old:self.changed(old)

    def set_grid(self,index):
        self.grid=(8,4,2,1)[index]
        self.width_units=max(self.grid,self.width_units)
        self.roll.setFocus()
        self.roll.update()

    def tempo_changed(self,value):
        if self.in_sync or value==self.song.bpm:return
        old=self.song.encode()
        self.song.bpm=value
        if self.song.mix:
            self.song.mix=False
            self.say('改变速度后使用纯乐谱。切回保留原声会恢复录音的原始速度。')
        self.changed(old)

    def mode_changed(self,index):
        old=self.song.encode()
        edition='chamber' if index==2 else 'original'
        if self.song.edition!=edition:
            previous=self.variants.get((self.cue,edition))
            if previous:
                doc=Song.decode(previous)
            else:
                doc=Song.arranged(self.cue) if index==2 else Song.original(self.cue)
            if index!=2:
                doc.mix=index==0 and doc.next_id<100000
                if doc.mix:doc.bpm=Song.original(self.cue).bpm
            self.variants[self.cue,self.song.edition]=old
            self.pause()
            self.documents[self.cue]=doc
            self.switch(self.index)
            self.changed(old)
            self.say('已切换乐谱，Ctrl+Z 可撤销。Ctrl+S 只保存当前版本，想保留两份可导出 JSON。')
            return
        if index==2:return
        if index==0 and self.song.next_id>=100000:
            self.sound_mode.setCurrentIndex(1)
            self.say('导入的 MIDI 只用乐谱演奏。原声混合适用于随附的三首原谱。')
            return
        self.song.mix=index==0
        if self.song.mix:
            self.song.bpm=Song.original(self.cue).bpm
        self.changed(old)
        self.say('原声混合会削弱修改处的旧音，叠加新音。叠在一起的乐器可能留有残音。'
                 if self.song.mix else '乐谱独立演奏，所有声音都由音符和所选乐器产生。')

    def listen(self,k,v=90):
        if not self.playing:
            self.audio.play(preview(self.track.program,k,v,self.song.edition))

    def timeline(self):
        return self.ab if self.ab and self.loop.isChecked() else (0,self.song.length)

    def start(self):
        self.audio.stop()
        start,stop=self.timeline()
        if not start<=self.pos<stop:self.pos=start
        try:
            if self.ab_btn.isChecked():
                source=edited_source(self.song)
                self.audio.play(source,self.song.secs(self.pos),self.song.secs(stop),True)
            else:
                token=(self.song.encode(),self.solo)
                if not self.cache or self.cache[0]!=token:
                    self.cache=(token,render(self.song,self.solo))
                self.audio.play(self.cache[1],self.song.secs(self.pos),self.song.secs(stop),True)
        except Exception as ex:
            self.say('无法播放  '+str(ex))
        self.update_time()

    def pause(self):
        self.audio.stop()
        self.update_time()

    def toggle(self):
        if self.playing:self.pause()
        else:self.start()
        self.roll.setFocus()

    def compare(self):
        if self.ab_btn.isChecked():
            if self.song.bpm!=Song.original(self.cue).bpm or self.song.bars!=32:
                self.ab_btn.setChecked(False)
                self.say('速度或长度与原录音不一致。请在原速度、32 小节下对照。')
                return
            self.say('对照中，保留剪切位置，忽略音符修改。再点「原曲对照」返回。')
        else:self.say('已回到编辑版。')
        if self.playing:self.start()

    def update_pos(self,seconds):
        self.pos=clamp(seconds/self.song.secs(1),0,self.song.length)
        if not self.roll.left<=self.pos<=self.roll.left+self.roll.visible-1:
            self.roll.hbar.setValue(round(self.pos-4))
        self.update_time()

    def finished(self):
        if self.loop.isChecked():
            self.pos=self.timeline()[0]
            self.start()
        self.update_time()

    def loop_changed(self):
        if self.playing:self.start()
        self.refresh()

    def seek(self,units,center=False):
        self.pos=clamp(units,0,self.song.length)
        if self.ab and not self.ab[0]<=self.pos<self.ab[1]:
            self.ab=None
        if center:self.roll.jump(self.pos)
        if self.playing:self.start()
        self.update_time()
        self.refresh()

    def rewind(self):
        self.seek(0,True)
        self.roll.setFocus()

    def marker_info(self,j):
        if self.song.edition=='chamber':
            return data.ARRANGED_MARKERS[self.index][j]
        return TIMES[self.index][j],*data.MARKERS[self.index][j]

    def marker(self,j):
        seconds,_,_=self.marker_info(j)
        if self.song.next_id>=100000:
            return seconds/self.song.secs(1)
        return self.song.from_source(seconds/Song.original(self.cue).secs(1))

    def go_time(self,j):
        if self.song.next_id<100000:
            _,_,idx=self.marker_info(j)
            original=self.song.template()
            ids={n.uid for n in original.tracks[idx].notes}
            target=next((i for i,t in enumerate(self.song.tracks) if any(n.uid in ids for n in t.notes)),None)
            if target is not None:
                if self.solo>=0:self.solo=target
                self.choose_track(target)
        self.seek(self.marker(j),True)
        if self.track.notes:
            near=min(self.track.notes,key=lambda n:abs(n.start-self.pos))
            if abs(near.start-self.pos)<=BEAT:
                self.roll.selected={near.uid}
                self.refresh()
        self.roll.setFocus()

    def delete_time(self):
        if self.ab:
            self.cut_bars(*self.ab)
            return
        self.pause()
        dlg=W.QDialog(self)
        dlg.setWindowTitle('剪掉一段时间')
        dlg.setMinimumWidth(350)
        col=W.QVBoxLayout(dlg)
        col.setSpacing(14)
        col.setContentsMargins(20,18,20,18)
        col.addWidget(caption('删除以下小节，后面的音乐会自动前移。','small'))
        edit=row(col)
        begin=Counter()
        last=Counter()
        for box in (begin,last):
            box.setRange(1,self.song.bar_count)
            box.setFixedWidth(72)
        begin.setValue(min(self.song.bar_count,int(self.pos//BAR)+1))
        last.setValue(min(self.song.bar_count,begin.value()+3))
        edit.addWidget(caption('从第'))
        edit.addWidget(begin)
        edit.addWidget(caption('小节到第'))
        edit.addWidget(last)
        edit.addWidget(caption('小节，含首尾'))
        info=caption('')
        col.addWidget(info)
        action=row(col)
        action.addStretch()
        action.addWidget(btn('取消',dlg.reject))
        confirm=btn('剪掉并接上',dlg.accept,'primary')
        action.addWidget(confirm)
        def preview_range():
            start=(begin.value()-1)*BAR
            end=min(last.value()*BAR,self.song.length)
            allowed=0<end-start<self.song.length
            confirm.setEnabled(allowed)
            info.setText(f'所有音轨及原声   {self.clock(start)} – {self.clock(end)}   →   全长 {self.clock(self.song.length-end+start)}'
                         if allowed else '请选有效的范围，并保留部分音乐。')
        begin.valueChanged.connect(preview_range)
        last.valueChanged.connect(preview_range)
        preview_range()
        begin.selectAll()
        begin.setFocus()
        if dlg.exec_()==W.QDialog.Accepted:
            self.cut_bars((begin.value()-1)*BAR,min(last.value()*BAR,self.song.length))

    def cut_bars(self,start,end):
        before=self.song.encode()
        try:
            self.song.cut(start,end)
        except ValueError as ex:
            self.say(str(ex))
            return
        self.ab=None
        self.roll.clear()
        self.pos=max(0,start-2*BEAT)
        self.changed(before)
        self.roll.jump(self.pos)
        self.say(f'已剪掉 {self.clock(start)} 到 {self.clock(end)}，全部音轨已接上。空格试听接缝，Ctrl+Z 撤销。')

    def store_file(self):
        path=self.project_file(self.cue)
        encoded=self.song.encode()
        Song.decode(encoded)
        if path.exists():
            current=path.read_bytes()
            if current!=self.saved[self.cue] and current!=encoded:
                raise ValueError('这首曲子的本地文件已被另一个窗口修改。请先另存，或重新打开该文件。')
            if current!=encoded:
                stamp=datetime.now().strftime('%Y%m%d-%H%M%S-%f')
                atomic(self.work/'history'/(self.cue+'-'+stamp+'.json'),current)
        atomic(path,encoded)
        self.saved[self.cue]=encoded
        self.tab_labels()

    def save(self):
        try:
            self.store_file()
            self.say('乐谱已保存。下次打开会接着编辑。游戏文件尚未改变。')
        except Exception as ex:
            W.QMessageBox.warning(self,'保存失败',str(ex))

    def load_document(self,path):
        if path.suffix.lower() in ('.midi','.mid'):
            s=data.read_midi(path,self.cue)
        else:
            s=Song.decode(path.read_bytes())
        if s.cue!=self.cue:self.switch(NAMES.index(s.cue))
        if path.resolve()==self.project_file(self.cue).resolve():self.saved[self.cue]=path.read_bytes()
        prev=self.song.encode()
        self.pause()
        self.documents[self.cue]=s
        self.switch(self.index)
        self.changed(prev)
        self.say('已载入 '+path.name+'。可按 Ctrl+Z 回退，按 Ctrl+S 保存。')

    def open_file(self):
        self.pause()
        folder=data.ARRANGED if self.song.edition=='chamber' else data.SCORES
        file,_=W.QFileDialog.getOpenFileName(self,'打开乐谱或 MIDI',str(self.work if self.work.is_dir() else folder),
                                              '乐谱 (*.json *.mid *.midi)')
        if file:
            try:self.load_document(Path(file))
            except Exception as ex:W.QMessageBox.warning(self,'没有载入乐谱',str(ex))

    def export_menu(self):
        menu=W.QMenu(self)
        menu.addAction('MIDI 多轨乐谱    Ctrl+E',self.export_midi)
        menu.addAction('可编辑工程副本   .json',lambda:self.export_file('json'))
        menu.addSeparator()
        menu.addAction('立体声音频   .wav',lambda:self.export_file('wav'))
        menu.addAction('游戏音频   .ogg',lambda:self.export_file('ogg'))
        menu.exec_(G.QCursor.pos())

    def export_midi(self):
        self.export_file('mid')

    def export_file(self,ext):
        base=self.work if self.work.is_dir() else ROOT
        file,_=W.QFileDialog.getSaveFileName(self,'导出编辑版',str(base/(TITLES[self.index]+'.'+ext)),
                                              ext.upper()+' (*.'+ext+')')
        if not file:return
        try:
            out=Path(file)
            if not out.suffix:out=out.with_suffix('.'+ext)
            if out.resolve().is_relative_to(data.HERE.resolve()) or out.resolve().is_relative_to(self.assets.resolve()):
                raise ValueError('请选择普通导出目录。要更新游戏资源，请使用「应用到模组」。')
            if ext=='mid':blob=self.song.midi()
            elif ext=='json':blob=self.song.encode()
            else:blob=encode(render(self.song),ext)
            atomic(out,blob)
            self.say('已导出  '+str(out))
        except Exception as ex:
            W.QMessageBox.warning(self,'无法导出',str(ex))

    def reset_song(self):
        self.pause()
        if W.QMessageBox.question(self,'还原原谱','还原当前曲目的初始音符和音色？这一步可以撤销。',
                                  W.QMessageBox.Yes|W.QMessageBox.No,W.QMessageBox.No)!=W.QMessageBox.Yes:return
        old=self.song.encode()
        self.documents[self.cue]=self.song.template()
        self.switch(self.index)
        self.changed(old)

    def apply(self,pack=None):
        self.store_file()
        score=Score(self.assets)
        if self.song.encode()==Song.original(self.cue).encode():
            blob=(data.SOURCES/(self.cue+'.ogg')).read_bytes()
        else:
            signal=render(self.song)
            if abs(signal).max()<.00001:
                raise ValueError('当前曲目没有声音。请检查静音按钮和音量。')
            blob=encode(signal,'ogg')
        score.cues[self.index].audio=blob
        return score.commit(self.backup,pack)

    def apply_dialog(self):
        self.pause()
        choices={'仅更新模组工程':None}
        for label,path in [('开发客户端',ROOT/'run/resourcepacks'/PACK),('PCL 实例',installed_pack())]:
            if path.parent.parent.is_dir():
                choices['工程 + '+label+'  ·  '+path.parent.parent.name]=path
        extra='将导出全部未静音音轨，忽略 S 独听和原曲对照。' if self.solo>=0 or self.ab_btn.isChecked() else ''
        selected,ok=W.QInputDialog.getItem(self,'应用到模组',
                     '替换「'+TITLES[self.index]+'」并备份当前游戏配乐。\n'+extra+'\n请选择目标',
                     list(choices),0,False)
        if not ok:return
        pack=choices[selected]
        try:
            W.QApplication.setOverrideCursor(Qt.WaitCursor)
            backup=self.apply(pack)
        except Exception as ex:
            W.QApplication.restoreOverrideCursor()
            W.QMessageBox.warning(self,'应用失败',str(ex))
            return
        W.QApplication.restoreOverrideCursor()
        self.say('已写入工程并同步试听包。首次到资源包中启用 FromDust-Music，此后按 F3 + T。' if pack else
                 '已写入工程。下次打包会包含这次修改。')
        self.status.setToolTip('备份  '+str(backup))

    def open_mixer(self):
        from score_studio import Editor
        self.pause()
        try:
            w=Editor(project=self.assets,backups=self.backup)
            w.setWindowModality(Qt.ApplicationModal)
            w.setAttribute(Qt.WA_DeleteOnClose)
            w.select(self.index)
            self.mixer=w
            w.show()
        except Exception as ex:W.QMessageBox.warning(self,'无法打开配乐调试',str(ex))

    def help(self):
        W.QMessageBox.information(self,'钢琴卷帘使用方法',
            '单击音轨，左键画音，右键删音。拖动音符改变音高和位置，拖右边缘改时长。\n'
            'Shift 框选多个音符，Ctrl 拖动复制，Alt 拖动细调。下方拖力度条。\n'
            '方向键移音，Shift + 上下升降八度，Ctrl+D 复制到后面。\n'
            '空格播放或暂停，点上方小节尺定位，拖出循环范围，右键清除。\n'
            '点「按小节剪」可直接填起止编号。也能框选小节尺再点「剪掉选段」，所有轨道一起前移。\n'
            '滚轮上下，Shift + 滚轮左右，Ctrl + 滚轮缩放。\n\n'
            'M 静音，S 单独试听音符。选乐器会改变整轨音色。要单独改几个音，可先点「拆到新轨」。\n'
            '重编版按新谱独立演奏。下拉切到旧谱，保留原声可能残留旧音，纯乐谱按旧谱演奏。\n'
            '原曲对照播放随附的原始录音。修改后自动返回编辑版。\n\n'
            'Ctrl+Z 撤销，Ctrl+Y 重做。Ctrl+S 只保存乐谱。\n'
            'Ctrl+E 导出多轨 MIDI。只有应用到模组才会改工程，应用前自动备份。')

    def closeEvent(self,e):
        self.audio.stop()
        unsaved=[k for k in NAMES if self.documents[k].encode()!=self.saved[k]]
        if unsaved:
            result=W.QMessageBox.question(self,'未保存的乐谱','要保存所有修改吗？只保存乐谱，不会写入游戏。',
                              W.QMessageBox.Save|W.QMessageBox.Discard|W.QMessageBox.Cancel,W.QMessageBox.Save)
            if result==W.QMessageBox.Cancel:
                self.update_time()
                e.ignore()
                return
            if result==W.QMessageBox.Save:
                ix=self.index
                try:
                    for cue in unsaved:
                        self.index=NAMES.index(cue)
                        self.store_file()
                except Exception as ex:
                    W.QMessageBox.warning(self,'保存失败',str(ex))
                    e.ignore()
                    return
                finally:
                    self.index=ix
                    self.tab_labels()
        e.accept()
