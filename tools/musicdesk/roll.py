"""Piano roll, note velocity editor, and a draggable song overview."""
from PyQt5 import QtCore as C, QtGui as G, QtWidgets as W
from .song import BAR,BEAT,COLORS,DRUMS,key

Qt=C.Qt
Color=G.QColor
Rect=C.QRect
INK='#ecf4f7'
QUIET='#96aab6'
MINT='#69e1c3'
GOLD='#ffd381'

def clamp(x,lo,hi):
    return max(lo,min(x,hi))

def label(p,rect,s,col=QUIET,size=12,align=Qt.AlignCenter,bold=False):
    f=G.QFont('Microsoft YaHei UI')
    f.setPixelSize(size)
    f.setBold(bold)
    p.setFont(f)
    p.setPen(Color(col))
    p.drawText(rect,align,str(s))

def triangle(p,x,y,fill):
    p.setPen(Qt.NoPen)
    p.setBrush(Color(fill))
    p.drawPolygon(G.QPolygon([C.QPoint(x-6,y),C.QPoint(x+6,y),C.QPoint(x,y+7)]))


class Overview(W.QWidget):
    def __init__(self,desk):
        super().__init__()
        self.desk=desk
        self.setFixedHeight(48)
        self.setCursor(Qt.PointingHandCursor)
        self.setToolTip('点击或拖动，定位到整首曲子中的任意位置')
        self.cache=None

    def invalidate(self):
        self.cache=None
        self.update()

    def paintEvent(self,event):
        d=self.desk
        s=d.song
        w,h=self.width(),self.height()
        if self.cache is None or self.cache.size()!=self.size():
            self.cache=G.QPixmap(self.size())
            p=G.QPainter(self.cache)
            p.fillRect(self.rect(),Color('#101c24'))
            lane=(h-8)/len(s.tracks)
            for i,t in enumerate(s.tracks):
                c=Color(COLORS[i])
                c.setAlpha(40 if t.mute or (d.solo>=0 and d.solo!=i) else (241 if i==d.active else 135))
                for n in t.notes:
                    y=int(4+i*lane+lane*(1-(n.pitch-30)/64)*.73)
                    p.fillRect(int(w*n.start/s.length),y,max(1,int(w*n.length/s.length)),2,c)
            for b in range(4,s.bar_count,4):
                p.fillRect(round(w*b*BAR/s.length),0,1,h,Color('#36444d'))
            p.end()
        p=G.QPainter(self)
        p.drawPixmap(0,0,self.cache)
        left=int(w*d.roll.left/s.length)
        right=min(w,int((d.roll.left+d.roll.visible)*w/s.length))
        col=Color(MINT)
        col.setAlpha(22)
        p.fillRect(left,0,right-left,h,col)
        p.setPen(Color('#7bcab9'))
        p.drawRect(left,0,max(1,right-left-1),h-1)
        if d.ab:
            x=int(d.ab[0]*w/s.length)
            p.fillRect(x,h-4,int(w*(d.ab[1]-d.ab[0])/s.length),4,Color(GOLD))
        x=min(w-1,int(d.pos*w/s.length))
        p.fillRect(x,0,2,h,Color(GOLD))

    def mousePressEvent(self,e):
        if e.button()==Qt.LeftButton:
            self.jump(e.x())

    def mouseMoveEvent(self,e):
        if e.buttons()&Qt.LeftButton:
            self.jump(e.x())

    def jump(self,x):
        d=self.desk
        at=clamp(round(x*d.song.length/self.width()),0,d.song.length-1)
        d.seek(at,center=True)


class Roll(W.QWidget):
    KEY=72
    TOP=34
    SCROLL=13
    def __init__(self,desk):
        super().__init__()
        self.desk=desk
        self.scale=6.0
        self.rh=18
        self.selected=set()
        self.mode=''
        self.hover=-1
        self.box=None
        self.hbar=W.QScrollBar(Qt.Horizontal,self)
        self.vbar=W.QScrollBar(Qt.Vertical,self)
        self.hbar.valueChanged.connect(self.scrolled)
        self.vbar.valueChanged.connect(self.update)
        self.setMinimumSize(500,278)
        self.setFocusPolicy(Qt.StrongFocus)
        self.setMouseTracking(True)
        self.setCursor(Qt.CrossCursor)
        self.clipboard=[]
        self.preview_pitch=None

    @property
    def lane(self):
        return self.height()-self.SCROLL-(76 if self.height()>355 else 58)

    @property
    def visible(self):
        return max(1,int((self.width()-self.KEY-self.SCROLL)/self.scale))

    @property
    def top(self):
        return 127-self.vbar.value()

    @property
    def left(self):
        return self.hbar.value()

    @property
    def rows(self):
        return max(1,(self.lane-self.TOP)//self.rh)

    def scrolled(self,*args):
        if hasattr(self.desk,'map'):
            self.desk.map.update()
        self.update()

    def resizeEvent(self,e):
        w,h=self.width(),self.height()
        self.hbar.setGeometry(self.KEY,h-self.SCROLL,w-self.KEY-self.SCROLL,self.SCROLL)
        self.vbar.setGeometry(w-self.SCROLL,self.TOP,self.SCROLL,self.lane-self.TOP)
        self.bounds()

    def bounds(self):
        self.hbar.setRange(0,max(0,self.desk.song.length-self.visible))
        self.hbar.setPageStep(self.visible)
        self.vbar.setRange(0,max(0,128-self.rows))
        self.vbar.setPageStep(self.rows)
        self.scrolled()

    def x(self,u):
        return round(self.KEY+(u-self.left)*self.scale)

    def y(self,pitch):
        return self.TOP+(self.top-pitch)*self.rh

    def pitch(self,y):
        return clamp(self.top-(y-self.TOP)//self.rh,0,127)

    def at(self,x,grid=1,floor=False):
        pos=(self.left+(x-self.KEY)/self.scale)/grid
        return clamp((int(pos) if floor else int(round(pos)))*grid,0,self.desk.song.length)

    def center_note(self):
        notes=self.desk.track.notes
        visible=[n for n in notes if self.left<=n.start<self.left+self.visible] or notes
        mid=round((max(n.pitch for n in visible)+min(n.pitch for n in visible))/2) if visible else 64
        self.vbar.setValue(127-mid-self.rows//2)

    def jump(self,pos):
        self.hbar.setValue(round(pos-self.visible*.33))
        self.center_note()

    def zoom(self,factor,around=None):
        if around is None:
            around=self.x(self.desk.pos)
            if around<self.KEY or around>self.width():
                around=(self.width()+self.KEY)//2
        anchor=self.left+(around-self.KEY)/self.scale
        self.scale=clamp(self.scale*factor,1.25,32.)
        self.bounds()
        self.hbar.setValue(round(anchor-(around-self.KEY)/self.scale))
        self.update()

    def wheelEvent(self,e):
        delta=e.angleDelta().y() or e.angleDelta().x()
        if not delta:return
        if e.modifiers() & Qt.ControlModifier:
            self.zoom(1.2 if delta>0 else 1/1.2,e.x())
        elif e.modifiers() & Qt.ShiftModifier or e.angleDelta().x():
            self.hbar.setValue(self.left-(1 if delta>0 else -1)*max(4,self.visible//8))
        else:
            self.vbar.setValue(self.vbar.value()-(3 if delta>0 else -3))
        e.accept()

    def note_rect(self,n):
        return Rect(self.x(n.start)+1,self.y(n.pitch)+1,max(2,self.x(n.end)-self.x(n.start)-2),self.rh-2)

    def paintEvent(self,event):
        p=G.QPainter(self)
        p.setRenderHint(G.QPainter.Antialiasing,False)
        d=self.desk
        s=d.song
        w,h=self.width()-self.SCROLL,self.height()-self.SCROLL
        lane=self.lane
        kit=d.track.program==128
        accent=Color(COLORS[d.active])
        p.fillRect(self.rect(),Color('#101b23'))
        p.fillRect(0,0,w,self.TOP,Color('#192931'))
        p.fillRect(0,lane,w,h-lane,Color('#0d171f'))
        p.setClipRect(0,self.TOP,w,lane-self.TOP)
        for k in range(self.top,max(-1,self.top-self.rows-2),-1):
            y=self.y(k)
            black=k%12 in (1,3,6,8,10)
            fill='#12212a' if black else '#192931'
            p.fillRect(self.KEY,y,w-self.KEY,self.rh-1,Color(fill))
            if k==self.hover:
                p.fillRect(self.KEY,y,w-self.KEY,self.rh-1,Color(255,255,255,13))
            if k%12==0:
                p.fillRect(self.KEY,y+self.rh-1,w-self.KEY,1,Color('#394e58'))
            keyw=self.KEY-6
            kc=accent if k==self.hover else Color('#c8d4d8' if k%12 else '#e7efef')
            if kit:
                p.fillRect(0,y,keyw,self.rh-1,Color('#38555e' if k in DRUMS else '#21323b') if k!=self.hover else accent)
            else:
                p.fillRect(0,y,keyw,self.rh if black else self.rh-1,kc)
                if black:
                    p.fillRect(0,y,44,self.rh-1,Color('#152029') if k!=self.hover else accent)
            if kit or not k%12 or k==self.hover:
                rect=Rect(1,y,(42 if black and not kit else keyw-2),self.rh)
                label(p,rect,key(k,kit),INK if kit and k!=self.hover else '#12212a',11,bold=k%12==0)
        p.setClipRect(self.KEY,0,w-self.KEY,h)
        minor=max(d.grid,2 if self.scale<5 else 1)
        for tick in range(self.left-self.left%minor,min(self.left+self.visible+2,s.length+1),minor):
            x=self.x(tick)
            if not tick%BAR:
                p.fillRect(x,0,1,h,Color('#40545f'))
                if tick<s.length:
                    label(p,Rect(x+7,0,46,self.TOP),str(tick//BAR+1),INK,12,Qt.AlignLeft|Qt.AlignVCenter,True)
                    if self.scale>4.6:
                        label(p,Rect(x+35,0,70,self.TOP),d.clock(tick),QUIET,11,Qt.AlignLeft|Qt.AlignVCenter)
            elif not tick%BEAT:
                p.fillRect(x,self.TOP-7,1,h-self.TOP+7,Color('#30444e'))
            elif self.scale*minor>=6:
                p.fillRect(x,self.TOP,1,lane-self.TOP,Color('#22343d'))
        if d.ab:
            x=self.x(d.ab[0])
            width=self.x(d.ab[1])-x
            p.fillRect(x,0,width,h,Color(231,180,90,18))
            p.fillRect(x,0,width,3,Color(GOLD))
        if self.x(s.length)<w:
            p.fillRect(self.x(s.length),0,w-self.x(s.length),h,Color('#0c1519'))
        p.setClipRect(self.KEY,self.TOP,w-self.KEY,lane-self.TOP)
        if d.ghost.isChecked():
            for idx,other in enumerate(s.tracks):
                if idx==d.active or other.mute or other.program==128:continue
                c=Color(COLORS[idx])
                c.setAlpha(49)
                for n in other.notes:
                    if self.left<=n.end and n.start<=self.left+self.visible+1:
                        p.fillRect(self.note_rect(n).adjusted(0,3,0,-3),c)
        p.setRenderHint(G.QPainter.Antialiasing,True)
        visible=[n for n in d.track.notes if self.left<=n.end and n.start<self.left+self.visible+1]
        for n in visible:
            rect=self.note_rect(n)
            if rect.top()>=lane or rect.bottom()<self.TOP:continue
            chosen=n.uid in self.selected
            c=Color(accent)
            c.setAlpha(147+int(.84*n.velocity))
            p.setBrush(Color('#fff3c8') if chosen else c)
            p.setPen(Qt.NoPen)
            p.drawRoundedRect(rect,2,2)
            if rect.width()>=27:
                label(p,rect,key(n.pitch,kit),'#102128',10,bold=True)
            if chosen and rect.width()>9:
                p.fillRect(rect.right()-3,rect.y()+3,2,rect.height()-6,Color('#977648'))
        if self.box:
            p.fillRect(self.box,Color(100,234,197,28))
            p.setPen(Color(MINT))
            p.drawRect(self.box)
        p.setClipRect(self.KEY,lane,w-self.KEY,h-lane)
        p.fillRect(self.KEY,lane,w-self.KEY,1,Color('#38515d'))
        for n in visible:
            x=self.x(n.start)+2
            top=h-5-round((h-lane-15)*n.velocity/127)
            c=Color('#fff3c8') if n.uid in self.selected else accent
            p.fillRect(x-1,top,2,h-top-4,c)
            p.setBrush(c)
            p.setPen(Qt.NoPen)
            p.drawEllipse(C.QPoint(x,top),3,3)
        p.setClipping(False)
        label(p,Rect(0,0,self.KEY-4,self.TOP),'小节',QUIET,12)
        label(p,Rect(0,lane,self.KEY-4,h-lane),'力度',QUIET,12)
        x=self.x(d.pos)
        if self.KEY<=x<w:
            p.fillRect(x,0,2,h,Color(GOLD))
            triangle(p,x+1,0,GOLD)

    def hit(self,pos):
        return next((n for n in reversed(self.desk.track.notes) if self.note_rect(n).adjusted(-1,-1,1,1).contains(pos)),None)

    def selection(self):
        return [n for n in self.desk.track.notes if n.uid in self.selected]

    def clear(self):
        self.selected.clear()
        self.mode=''
        self.box=None
        self.update()

    def audition(self,k,velocity=88):
        if self.preview_pitch!=k:
            self.preview_pitch=k
            self.desk.listen(k,velocity)

    def ruler_pos(self,x):
        snap=self.at(x,self.snap)
        bar=self.at(x,BAR)
        return bar if self.snap!=1 and abs(self.x(bar)-x)<=5 else snap

    def mousePressEvent(self,e):
        self.setFocus()
        d=self.desk
        self.preview_pitch=None
        self.press=e.pos()
        self.mode=''
        if e.button() not in (Qt.LeftButton,Qt.RightButton):return
        self.snap=1 if e.modifiers()&Qt.AltModifier else d.grid
        k=self.pitch(e.y())
        pos=self.at(e.x(),self.snap,True)
        if e.x()<self.KEY:
            if self.TOP<=e.y()<self.lane:
                self.mode='key'
                self.audition(k)
            return
        if e.y()<self.TOP:
            if e.button()==Qt.RightButton:
                d.ab=None
                if d.playing:d.start()
                d.map.update()
                d.refresh()
            else:
                self.mode='ruler'
                self.selected.clear()
                self.anchor=self.ruler_pos(e.x())
                d.seek(self.anchor)
            return
        if e.y()>=self.lane:
            near=sorted(d.track.notes,key=lambda n:abs(self.x(n.start)+2-e.x()))
            if near and abs(self.x(near[0].start)+2-e.x())<=8:
                n=near[0]
                if n.uid not in self.selected:self.selected={n.uid}
                self.mode='velocity'
                self.before=d.song.encode()
                self.velocity(e.y())
            return
        n=self.hit(e.pos())
        if e.button()==Qt.RightButton:
            if n:
                self.selected={n.uid}
                self.remove()
            return
        if e.button()!=Qt.LeftButton:return
        if e.modifiers()&Qt.ShiftModifier:
            if n:
                self.selected.symmetric_difference_update({n.uid})
                d.refresh()
            else:
                self.mode='box'
                self.old_sel=self.selected.copy() if e.modifiers()&Qt.ControlModifier else set()
            return
        self.before=d.song.encode()
        if not n:
            if pos>=d.song.length:return
            self.mode='draw'
            self.anchor=pos
            self.drawing=d.song.add(d.active,pos,min(d.width_units,d.song.length-pos),k,d.last_velocity)
            self.selected={self.drawing.uid}
            self.audition(k,d.last_velocity)
        else:
            if n.uid not in self.selected:self.selected={n.uid}
            self.audition(k,n.velocity)
            resize=self.note_rect(n).right()-e.x()<min(6,self.note_rect(n).width()//3)
            self.mode='resize' if resize else 'move'
            if e.modifiers()&Qt.ControlModifier:
                self.mode='move'
                self.selected={d.song.add(d.active,v.start,v.length,v.pitch,v.velocity).uid for v in self.selection()}
            self.initial=[(v,v.start,v.length,v.pitch) for v in self.selection()]
        d.refresh()

    def velocity(self,y):
        bottom=self.height()-self.SCROLL-5
        value=clamp(round((bottom-y)*127/(bottom-self.lane-10)),1,127)
        for n in self.selection():
            n.velocity=value
        self.desk.last_velocity=value
        self.desk.refresh()

    def mouseMoveEvent(self,e):
        d=self.desk
        k=self.pitch(e.y())
        if self.hover!=k:
            self.hover=k
            self.update()
        if self.mode=='key':
            self.audition(k)
        elif self.mode=='velocity':
            self.velocity(e.y())
        elif self.mode=='ruler':
            if abs(e.x()-self.press.x())>3:
                end=self.ruler_pos(e.x())
                if end!=self.anchor:
                    d.ab=(min(end,self.anchor),max(end,self.anchor))
                    d.loop.setChecked(True)
                    d.map.update()
                    d.refresh()
        elif self.mode=='draw':
            if abs(e.x()-self.press.x())>4:
                end=self.at(e.x(),self.snap)
                self.drawing.start=min(end,self.anchor)
                self.drawing.length=min(d.song.length-self.drawing.start,max(self.snap,abs(end-self.anchor)))
                d.refresh()
        elif self.mode=='box':
            self.box=Rect(self.press,e.pos()).normalized()
            self.selected=self.old_sel|{n.uid for n in d.track.notes if self.box.intersects(self.note_rect(n))}
            d.refresh()
        elif self.mode in ('move','resize'):
            dx=round((e.x()-self.press.x())/(self.scale*self.snap))*self.snap
            if self.mode=='move':
                dx=clamp(dx,-min(t for _,t,_,_ in self.initial),d.song.length-max(t+l for _,t,l,_ in self.initial))
                dy=clamp(k-self.pitch(self.press.y()),-min(v for *_,v in self.initial),127-max(v for *_,v in self.initial))
                for n,t,l,p in self.initial:
                    n.start=t+dx
                    n.pitch=p+dy
                self.audition(self.initial[0][0].pitch)
            else:
                for n,t,l,p in self.initial:
                    n.length=clamp(l+dx,1,d.song.length-t)
            d.refresh()
        else:
            n=self.hit(e.pos())
            edge=n and self.note_rect(n).right()-e.x()<min(6,self.note_rect(n).width()//3)
            self.setCursor(Qt.PointingHandCursor if e.x()<self.KEY or e.y()<self.TOP else
                           Qt.SizeVerCursor if e.y()>=self.lane else
                           Qt.SizeHorCursor if edge else Qt.SizeAllCursor if n else Qt.CrossCursor)

    def leaveEvent(self,e):
        self.hover=-1
        self.update()

    def mouseReleaseEvent(self,e):
        if self.mode in ('move','draw','resize','velocity'):
            if self.mode in ('draw','resize') and len(self.selected)==1:
                self.desk.width_units=self.selection()[0].length
            self.desk.changed(self.before)
        elif self.mode=='ruler' and self.desk.ab and self.desk.playing:
            self.desk.seek(self.desk.ab[0])
        self.box=None
        self.mode=''
        self.preview_pitch=None
        self.update()

    def remove(self):
        d=self.desk
        before=d.song.encode()
        d.track.notes[:]=[n for n in d.track.notes if n.uid not in self.selected]
        self.clear()
        d.changed(before)

    def select_all(self):
        self.selected={n.uid for n in self.desk.track.notes}
        self.desk.refresh()

    def copy(self):
        group=self.selection()
        if group:
            self.clipboard=[n.data()[:4] for n in group]
            self.desk.say(f'已复制 {len(group)} 个音符。点小节尺定位，按 Ctrl+V 粘贴。')

    def paste(self,duplicate=False):
        d=self.desk
        if duplicate:
            if not self.selected:return
            self.copy()
        if not self.clipboard:return
        before=d.song.encode()
        left=min(t for t,*_ in self.clipboard)
        right=max(t+l for t,l,*_ in self.clipboard)
        cursor=int(d.pos//d.grid)*d.grid
        offset=(right if duplicate else cursor)-left
        if offset+right>d.song.length:
            d.say('结尾空间不够。请把播放线移到更早的位置。')
            return
        self.selected={d.song.add(d.active,t+offset,l,k,v).uid for t,l,k,v in self.clipboard}
        if not self.left<=left+offset<self.left+self.visible:
            self.jump(left+offset)
        d.changed(before)

    def shift(self,delta=0,semitones=0):
        d=self.desk
        group=self.selection()
        if not group:return
        if any(n.start+delta<0 or n.end+delta>d.song.length or not 0<=n.pitch+semitones<=127 for n in group):
            return
        before=d.song.encode()
        for n in group:
            n.start+=delta
            n.pitch+=semitones
        d.changed(before)
        if semitones:
            d.listen(group[0].pitch,group[0].velocity)

    def keyPressEvent(self,e):
        k=e.key()
        if e.matches(G.QKeySequence.Copy):self.copy()
        elif e.matches(G.QKeySequence.Cut):
            if self.selected:
                self.copy()
                self.remove()
        elif e.matches(G.QKeySequence.Paste):self.paste()
        elif e.matches(G.QKeySequence.SelectAll):self.select_all()
        elif k==Qt.Key_D and e.modifiers()&Qt.ControlModifier:self.paste(True)
        elif k==Qt.Key_Escape:
            if self.mode in ('move','draw','resize','velocity'):
                self.desk.replace_state(self.before)
            self.clear()
            self.desk.refresh()
        elif k in (Qt.Key_Delete,Qt.Key_Backspace):
            if self.desk.ab and not self.selected:self.desk.delete_time()
            else:self.remove()
        elif k in (Qt.Key_Left,Qt.Key_Right):
            self.shift(delta=self.desk.grid*(1 if k==Qt.Key_Right else -1))
        elif k in (Qt.Key_Up,Qt.Key_Down):
            self.shift(semitones=(12 if e.modifiers()&Qt.ShiftModifier else 1)*(1 if k==Qt.Key_Up else -1))
        else:super().keyPressEvent(e)
