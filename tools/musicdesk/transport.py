"""One local playback channel. Changing cues or editing always replaces the old buffer."""
import numpy as np
from PyQt5 import QtCore as C, QtMultimedia as M
from .voices import RATE


class Transport(C.QObject):
    position=C.pyqtSignal(float)
    ended=C.pyqtSignal()
    error=C.pyqtSignal(str)
    def __init__(self,parent):
        super().__init__(parent)
        self.out=None
        self.data=None
        self.timer=C.QTimer(self)
        self.timer.setInterval(24)
        self.timer.timeout.connect(self.update_position)
        self.transport=False

    def stop(self):
        self.timer.stop()
        self.transport=False
        if self.out is not None:
            self.out.stop()
            self.out.deleteLater()
            self.out=None
            self.data.close()
            self.data.deleteLater()
            self.data=None

    def play(self,samples,start=0.,stop=None,timeline=False):
        self.stop()
        fmt=M.QAudioFormat()
        fmt.setCodec('audio/pcm')
        fmt.setSampleRate(RATE)
        fmt.setSampleSize(16)
        fmt.setChannelCount(2)
        fmt.setByteOrder(M.QAudioFormat.LittleEndian)
        fmt.setSampleType(M.QAudioFormat.SignedInt)
        device=M.QAudioDeviceInfo.defaultOutputDevice()
        if not device.isFormatSupported(fmt):
            self.error.emit('未找到可播放 48 kHz 立体声的音频设备，仍可编辑和导出。')
            return
        first=round(start*RATE)
        last=len(samples) if stop is None else min(len(samples),round(stop*RATE))
        if last<=first:
            return
        audio=samples[first:last]
        pcm=(np.clip(audio,-1,1)*32767).astype('<i2')
        edge=min(len(pcm)//2,160)
        if edge:
            pcm[:edge]=(pcm[:edge]*np.linspace(0.,1.,edge)[:,None]).astype('<i2')
            pcm[-edge:]=(pcm[-edge:]*np.linspace(1.,0.,edge)[:,None]).astype('<i2')
        self.data=C.QBuffer(self)
        self.data.setData(pcm.tobytes())
        self.data.open(C.QIODevice.ReadOnly)
        self.out=M.QAudioOutput(device,fmt,self)
        self.out.setBufferSize(RATE*4//15)
        self.offset=start
        self.end=last/RATE
        self.transport=timeline
        self.out.start(self.data)
        self.timer.start()

    def update_position(self):
        if self.out is None:return
        if self.out.state()==M.QAudio.StoppedState:
            self.stop()
            self.error.emit('音频设备停止了播放。请检查系统输出。')
            return
        if self.out.state()==M.QAudio.IdleState and self.data.atEnd():
            timeline=self.transport
            self.stop()
            if timeline:
                self.position.emit(self.end)
                self.ended.emit()
            return
        if self.transport:
            t=self.offset+self.out.processedUSecs()/1.e6
            self.position.emit(min(t,self.end))
