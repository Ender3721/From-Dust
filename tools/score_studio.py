"""Standalone Qt editor. Imports are staged in memory until the author applies them."""
import sys
from pathlib import Path
from score_assets import ROOT, ASSETS, Score, installed_pack, convert, decode
import numpy as np
from PyQt5 import QtCore as C, QtGui as G, QtWidgets as W, QtMultimedia as M

Qt = C.Qt
LABELS = ('准备阶段', '一阶段战斗', '二阶段战斗')
NOTES = ('蓄势  ·  两次休眠', '逆流  ·  首次苏醒', '碎星  ·  再次苏醒')
COLORS = ('#62e6c6', '#ffbf68', '#e0abff')


def stamp(seconds):
    return '%02d:%02d' % divmod(max(0, int(seconds)), 60)


class Waveform(W.QWidget):
    seek = C.pyqtSignal(float)

    def __init__(self):
        super().__init__()
        self.setMinimumHeight(128)
        self.setCursor(Qt.PointingHandCursor)
        self.fraction = 0.
        self.dragging = False
        self.peaks = []
        self.color = COLORS[0]

    def load(self, data, color):
        self.color = color
        width = min(len(data), 3000)
        block = len(data) // width
        peaks = np.max(abs(data[:width*block].reshape(width, -1)), axis=1)
        self.peaks = np.sqrt(peaks / max(.001, peaks.max()))
        self.fraction = 0
        self.update()

    def paintEvent(self, event):
        p = G.QPainter(self)
        w, h = self.width(), self.height()
        p.fillRect(self.rect(), G.QColor('#0c181e'))
        for i in range(1, 8):
            p.fillRect(w*i//8, 0, 1, h, G.QColor('#213139'))
        p.fillRect(0, h//2, w, 1, G.QColor('#324952'))
        x = round((w-2)*self.fraction)
        dim = G.QColor(self.color)
        dim.setAlpha(108)
        for px in range(0, w, 4):
            lo, hi = px*len(self.peaks)//w, (px+4)*len(self.peaks)//w
            y = max(1, int(max(self.peaks[lo:max(lo+1,hi)], default=0)*(h*.44)))
            p.fillRect(px, h//2-y, 2, 2*y, G.QColor(self.color) if px <= x else dim)
        p.fillRect(x, 0, 2, h, G.QColor('#fffbeb'))
        p.fillRect(x-3, 0, 8, 6, G.QColor('#fffbeb'))

    def mousePressEvent(self, e):
        if e.button()==Qt.LeftButton:
            self.dragging = True
            self.drag(e)

    def mouseMoveEvent(self, e):
        if e.buttons() & Qt.LeftButton:
            self.drag(e)

    def drag(self, e):
        self.fraction=max(0., min(.999, e.x()/self.width()))
        self.update()

    def mouseReleaseEvent(self, e):
        if e.button()==Qt.LeftButton:
            self.dragging = False
            self.seek.emit(max(0., min(.999, e.x()/self.width())))


class Editor(W.QWidget):
    def __init__(self, project=ASSETS, pack=None, backups=None):
        super().__init__()
        self.score=Score(project)
        self.pack = pack or installed_pack()
        self.explicit_pack = pack is not None
        self.backups = backups or ROOT / '.music-backups'
        self.dirty=False
        self.index=0
        self.output=None
        self.pos=0
        self.duration=0
        self.timer=C.QTimer(self)
        self.timer.setInterval(50)
        self.timer.timeout.connect(self.refresh)
        self.setWindowTitle('寸土工坊  ·  星钟配乐')
        self.setMinimumSize(740,538)
        self.resize(854,585)
        self.setStyleSheet("""
            QWidget {background:#111e24; color:#f3f2e9; font:14px "Microsoft YaHei UI";}
            QLabel {background:transparent}
            QLabel[muted="true"] {color:#a4bac1; font-size:13px}
            QPushButton {background:#21343c; border:1px solid #354d57; border-radius:6px;
                font-size:14px;padding:7px 15px; min-height:19px}
            QPushButton:hover {background:#304c58;border-color:#608291}
            QPushButton:pressed {background:#182831}
            QPushButton:disabled {color:#718690}
            QPushButton#save {background:#66e4c5; color:#0e2423; font-weight:600; padding:10px 23px}
            QPushButton#save:hover {background:#9af0da}
            QSlider::groove:horizontal {height:6px; background:#344e58;border-radius:3px;}
            QSlider::handle:horizontal {width:14px; margin:-5px 0;border-radius:6px; background:#fffbef;}
            QSlider::sub-page:horizontal {background:#60dfbf; border-radius:3px}
            QCheckBox {spacing:8px;color:#b4c9cf}
            QCheckBox::indicator {width:13px;height:13px; background:#142027;border:1px solid #567580;border-radius:3px}
            QCheckBox::indicator:checked {background:#60dfbf; border:2px solid #296451}
        """)
        base=W.QVBoxLayout(self)
        base.setContentsMargins(28,23,28,22)
        base.setSpacing(13)
        def row():
            r=W.QHBoxLayout()
            r.setSpacing(10)
            base.addLayout(r)
            return r

        def muted(s):
            label=W.QLabel(s)
            label.setProperty('muted',True)
            return label

        def button(txt, slot):
            b=W.QPushButton(txt)
            b.clicked.connect(slot)
            b.setCursor(Qt.PointingHandCursor)
            return b

        head=row()
        title=W.QLabel('终焉星钟')
        title.setStyleSheet('font-size:24px;font-weight:600;')
        head.addWidget(title)
        head.addWidget(muted(' /  配乐调试'))
        head.addStretch()
        head.addWidget(button('载入备份',self.history))
        head.addWidget(button('打开音频目录',self.open_dir))
        tabs=row()
        self.tabs=[]
        for i in range(3):
            b=button('',lambda checked, n=i:self.select(n))
            b.setMinimumHeight(66)
            b.setMinimumWidth(195)
            tabs.addWidget(b,1)
            self.tabs.append(b)

        info=row()
        self.file=W.QLabel()
        info.addWidget(self.file,1)
        self.time=W.QLabel()
        self.time.setStyleSheet('font: 15px Consolas; color:#c6dadf')
        info.addWidget(self.time)
        self.wave=Waveform()
        self.wave.seek.connect(self.seek)
        base.addWidget(self.wave,1)
        controls=row()
        self.play=button('播放',self.toggle)
        self.play.setFixedWidth(94)
        W.QShortcut(G.QKeySequence('Space'),self,self.toggle)
        self.loop=W.QCheckBox('循环')
        self.loop.setChecked(True)
        controls.addWidget(self.play)
        controls.addWidget(button('从头',lambda:self.seek(0)))
        controls.addWidget(self.loop)
        controls.addStretch()
        controls.addWidget(muted('曲目音量'))
        self.gain=W.QSlider(Qt.Horizontal)
        self.gain.setFixedWidth(170)
        self.gain.setRange(1,100)
        self.gain.valueChanged.connect(self.adjust)
        controls.addWidget(self.gain)
        self.level=W.QLabel()
        self.level.setFixedWidth(48)
        self.level.setAlignment(Qt.AlignRight|Qt.AlignVCenter)
        controls.addWidget(self.level)
        replace=row()
        replace.addWidget(button('替换这首',self.browse))
        replace.addWidget(muted('支持 WAV、MP3、Ogg 和 FLAC，保存时写入 Ogg Vorbis'))
        replace.addStretch()
        self.sync_pack=W.QCheckBox('同步 PCL 试听包')
        self.sync_pack.setToolTip(str(self.pack))
        self.sync_pack.setEnabled(self.pack.parent.parent.is_dir())
        self.sync_pack.setChecked(self.explicit_pack)
        self.sync_pack.clicked.connect(lambda:self.notice())
        replace.addWidget(self.sync_pack)
        line=W.QFrame()
        line.setStyleSheet('background:#2b4049')
        line.setFixedHeight(1)
        base.addWidget(line)
        footer=row()
        self.status=muted('')
        self.status.setWordWrap(True)
        footer.addWidget(self.status,1)
        self.undo=button('撤销修改',self.reset)
        footer.addWidget(self.undo)
        self.save=button('应用到工程',self.commit)
        self.save.setObjectName('save')
        footer.addWidget(self.save)
        self.select(0)
        self.notice()

    @property
    def cue(self):
        return self.score.cues[self.index]

    def set_tabs(self):
        for i, b in enumerate(self.tabs):
            c=COLORS[i] if i==self.index else '#b4c8cf'
            border=c if i==self.index else '#344e58'
            bg='#20353b' if i==self.index else '#192a31'
            b.setStyleSheet(f'QPushButton {{background:{bg}; text-align:left; padding-left:17px;'
                            f'color:{c}; border:1px solid {border};font-size:14px;}}'
                            f'QPushButton:hover {{border:1px solid {COLORS[i]};}}')
            b.setText(f'0{i+1}    {LABELS[i]}       {self.score.cues[i].gain}%\n{NOTES[i]}')

    def notice(self, msg=''):
        self.undo.setText('撤销修改' if self.dirty else '重新载入')
        self.status.setText(msg or ('修改只在试听中生效，应用时自动备份原文件。' if self.dirty else
            '选曲试听，点击波形定位。应用后在游戏中按 F3 + T 重载。' if self.sync_pack.isChecked() else
            '选曲试听，点击波形定位。应用后重新打包即可发布。'))

    def select(self, index):
        self.stop()
        self.index=index
        self.set_tabs()
        data, self.rate=decode(self.cue.audio)
        self.wave.load(data,COLORS[index])
        self.duration=len(data)/self.rate
        if data.shape[1]==1:
            data=np.repeat(data,2,axis=1)
        self.pcm=(np.clip(data,-1,1)*32767).astype('<i2').tobytes()
        self.file.setText(self.fontMetrics().elidedText(self.cue.original or self.cue.filename.name,
                                                       Qt.ElideMiddle,420))
        self.file.setStyleSheet('color:'+COLORS[index]+';font:15px "Microsoft YaHei UI"')
        self.gain.blockSignals(True)
        self.gain.setValue(self.cue.gain)
        self.gain.blockSignals(False)
        self.level.setText(f'{self.cue.gain}%')
        self.play.setStyleSheet('QPushButton {color:#0c181d; font-weight:bold; background:'+COLORS[index]+';}')
        self.seek(0)

    def adjust(self,value):
        self.cue.gain=value
        self.level.setText(f'{value}%')
        if self.output is not None:
            self.output.setVolume(value/100)
        self.dirty=True
        self.set_tabs()
        self.notice()

    def display(self):
        if self.wave.dragging:
            return
        self.wave.fraction=min(1.,self.pos/self.duration)
        self.wave.update()
        self.time.setText(f'{stamp(self.pos)}   /   {stamp(self.duration)}')

    def seek(self,fraction):
        restart=self.output is not None
        self.stop()
        self.pos=self.duration*fraction
        self.display()
        if restart:
            self.toggle()

    def stop(self):
        self.timer.stop()
        if self.output is not None:
            self.output.stop()
            self.output.deleteLater()
            self.output=None
            self.buffer.close()
            self.buffer.deleteLater()
        self.play.setText('播放')

    def toggle(self):
        if self.output is not None:
            self.stop()
            return
        if self.pos>=self.duration-.03:
            self.pos=0.
        fmt=M.QAudioFormat()
        fmt.setCodec('audio/pcm')
        fmt.setSampleRate(self.rate)
        fmt.setSampleSize(16)
        fmt.setChannelCount(2)
        fmt.setByteOrder(M.QAudioFormat.LittleEndian)
        fmt.setSampleType(M.QAudioFormat.SignedInt)
        device=M.QAudioDeviceInfo.defaultOutputDevice()
        if not device.isFormatSupported(fmt):
            self.notice('没有可用的立体声设备，请检查 Windows 音频输出。')
            return
        self.buffer=C.QBuffer(self)
        self.buffer.setData(self.pcm)
        self.buffer.open(C.QIODevice.ReadOnly)
        self.buffer.seek(int(self.pos*self.rate)*4)
        self.offset=self.pos
        self.output=M.QAudioOutput(device,fmt,self)
        self.output.setVolume(self.cue.gain/100)
        self.output.start(self.buffer)
        self.play.setText('暂停')
        self.timer.start()

    def refresh(self):
        if not self.output:
            return
        if self.output.state()==M.QAudio.StoppedState:
            self.stop()
            self.notice('播放已停止，请检查音频设备。')
            return
        self.pos=min(self.duration,self.offset+self.output.processedUSecs()/1e6)
        if self.output.state()==M.QAudio.IdleState and self.buffer.atEnd():
            self.stop()
            self.pos=self.duration
            if self.loop.isChecked():
                self.toggle()
        self.display()

    def browse(self):
        path, _=W.QFileDialog.getOpenFileName(self,'选择配乐','','音频 (*.ogg *.flac *.wav *.mp3)')
        if path:
            self.replace(Path(path))

    def replace(self,path):
        self.stop()
        try:
            W.QApplication.setOverrideCursor(Qt.WaitCursor)
            audio=convert(path)
            self.cue.audio=audio
            self.cue.original=path.name
            self.dirty=True
            self.select(self.index)
            self.notice()
        except Exception as ex:
            W.QMessageBox.warning(self,'无法载入文件',str(ex))
        finally:
            W.QApplication.restoreOverrideCursor()

    def open_dir(self):
        G.QDesktopServices.openUrl(C.QUrl.fromLocalFile(str((self.score.path / self.cue.filename).parent)))

    def history(self):
        if not self.backups.exists():
            self.notice('首次应用后，这里会出现原配乐备份。')
            return
        path, ok = W.QInputDialog.getItem(self,'载入备份','选择一版配乐试听，应用后才会写回工程',
              [f.parent.name for f in sorted(self.backups.glob('*/sounds.json'), reverse=True)],0,False)
        if not ok:
            return
        self.stop()
        try:
            self.score.restore(self.backups / path)
            self.dirty=True
            self.select(self.index)
            self.notice('已载入备份。应用后生效，撤销可回到当前工程。')
        except Exception as ex:
            W.QMessageBox.warning(self,'无法打开备份',str(ex))

    def reset(self):
        self.stop()
        try:
            score=Score(self.score.path)
            decode(score.cues[self.index].audio)
            self.score=score
        except Exception as ex:
            W.QMessageBox.warning(self,'无法重新载入',str(ex))
            return
        self.dirty=False
        self.select(self.index)
        self.notice()

    def commit(self):
        self.stop()
        pack=self.pack if self.sync_pack.isChecked() and self.pack.parent.parent.is_dir() else None
        try:
            backup=self.score.commit(self.backups,pack)
        except Exception as ex:
            W.QMessageBox.warning(self,'无法应用到工程',str(ex))
            return
        self.dirty=False
        self.select(self.index)
        self.notice('已同步。首次启用 FromDust-Music，此后按 F3 + T 重载。' if pack else
                    '工程已保存。重新打包后即可发布。')
        self.status.setToolTip('原文件备份在 '+str(backup))

    def closeEvent(self,event):
        self.stop()
        if self.dirty and W.QMessageBox.question(self,'未保存修改','放弃未应用的调音和替换？',
                W.QMessageBox.Yes|W.QMessageBox.No,W.QMessageBox.No)!=W.QMessageBox.Yes:
            event.ignore()
            return
        event.accept()


if __name__=='__main__':
    W.QApplication.setAttribute(Qt.AA_EnableHighDpiScaling,True)
    app=W.QApplication(sys.argv)
    app.setStyle('Fusion')
    try:
        editor=Editor()
    except Exception as exc:
        W.QMessageBox.critical(None,'无法打开星钟配乐',str(exc))
        sys.exit(1)
    editor.show()
    sys.exit(app.exec_())
