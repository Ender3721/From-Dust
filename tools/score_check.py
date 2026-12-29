"""Exercise the editor with the shipped audio and a private dummy resource pack.

Run with python -B tools/score_check.py after starting the editor at least once.
No application window or sounds, and no writes to the project or a player profile.
"""
import io
import json
import os
import shutil
import tempfile
from pathlib import Path
from unittest.mock import patch

if os.name != 'nt':
    os.environ.setdefault('QT_QPA_PLATFORM', 'offscreen')

import score_assets as a
import score_studio as ui
from PyQt5.QtTest import QTest


class SilentPlayer:
    def __init__(self, device, fmt, parent):
        assert fmt.sampleRate() in (48000, 44100) and fmt.sampleSize()==16
        assert fmt.channelCount()==2
        self.status=ui.M.QAudio.ActiveState
        self.gain=0
        self.clock=0

    def start(self, buffer):
        assert buffer.isOpen()
        self.offset=buffer.pos()

    def setVolume(self, value):
        self.gain=value

    def state(self):
        return self.status

    def processedUSecs(self):
        return self.clock

    def stop(self):
        self.status=ui.M.QAudio.StoppedState

    def deleteLater(self):
        pass


class Device:
    def isFormatSupported(self, fmt):
        return True

    @staticmethod
    def defaultOutputDevice():
        return Device()


def fail(*args):
    raise AssertionError(str(args[-1]))


def verify(root):
    app=ui.W.QApplication([])
    app.setStyle('Fusion')
    project=root/'project'
    backup=root/'backups'
    pack=root/'scratch/resourcepacks'/a.PACK
    pack.parent.parent.mkdir(parents=True)
    shutil.copytree(a.ASSETS/a.DIR,project/a.DIR)
    events=project/'sounds.json'
    base=json.loads((a.ASSETS/'sounds.json').read_bytes())
    base['unrelated']={'sounds':['other']}
    events.write_text(json.dumps(base),'utf8')
    orig=a.Score(project)
    w=ui.Editor(project,pack,backup)
    w.setAttribute(ui.Qt.WA_DontShowOnScreen)
    w.show()
    app.processEvents()
    assert w.duration>0 and w.play.text()=='播放' and not w.dirty
    for i in (1,2,0):
        w.tabs[i].click()
        assert w.cue.name==a.NAMES[i] and w.wave.color==ui.COLORS[i]
        assert w.gain.value()==orig.cues[i].gain and w.pos==0
    w.gain.setValue(39)
    w.tabs[2].click()
    w.tabs[0].click()
    assert w.gain.value()==39 and w.dirty and not backup.exists()
    w.undo.click()
    assert w.gain.value()==orig.cues[0].gain and not w.dirty
    print('PASS tabs, per-cue mix, undo and reload')
    with patch.object(ui.M,'QAudioDeviceInfo',Device), patch.object(ui.M,'QAudioOutput',SilentPlayer):
        w.play.click()
        assert w.output.offset==0 and w.timer.isActive()
        old=w.output
        QTest.mouseClick(w.wave,ui.Qt.LeftButton,ui.Qt.NoModifier,w.wave.rect().center())
        assert old.state()==ui.M.QAudio.StoppedState and w.output.offset==int(w.rate*w.pos)*4
        assert abs(w.pos/w.duration-.5)<.01 and w.play.text()=='暂停'
        w.gain.setValue(37)
        assert w.output.gain==.37
        w.output.clock=100000
        w.refresh()
        assert abs(w.pos-w.offset-.1)<.001
        w.play.click()
        assert w.output is None and not w.timer.isActive()
        w.play.click()
        assert w.output.offset>0
        w.buffer.seek(w.buffer.size())
        w.output.status=ui.M.QAudio.IdleState
        w.refresh()
        assert w.output.offset==0 and w.pos==0
        w.loop.setChecked(False)
        w.buffer.seek(w.buffer.size())
        w.output.status=ui.M.QAudio.IdleState
        w.refresh()
        assert w.output is None and w.pos==w.duration
    print('PASS silent transport, seek, pause, resume, live volume and loop')
    w.tabs[1].click()
    sample,rate=a.decode(w.cue.audio)
    wav=root/'试听 文件.wav'
    a.sf.write(wav,sample[:rate:2,0],rate//2)
    w.replace(wav)
    assert w.duration==1 and w.rate==48000 and len(w.pcm)==48000*4
    assert w.cue.original==wav.name and w.dirty
    assert not pack.exists() and orig.initial==a.Score(project).initial
    for ext in ('mp3','flac','ogg'):
        test_audio=root/('sample.'+ext)
        a.sf.write(test_audio,sample[:rate],rate)
        data=a.convert(test_audio)
        assert data.startswith(b'OggS') and a.sf.info(io.BytesIO(data)).subtype=='VORBIS'
        if ext=='ogg':
            assert data==test_audio.read_bytes()
    print('PASS WAV, MP3, FLAC and Ogg imports, mono resample and Vorbis passthrough')
    w.save.click()
    assert not w.dirty
    snapshot=next(backup.iterdir())
    assert a.Score(snapshot).initial==orig.initial
    after=a.Score(project)
    preview=a.Score(pack/'assets/mcmod')
    assert after.cues[0].gain==37 and after.cues[0].audio==orig.cues[0].audio
    assert after.cues[1].audio!=orig.cues[1].audio and after.cues[2]==orig.cues[2]
    assert preview.cues==after.cues and json.loads((pack/'pack.mcmeta').read_bytes())==a.META
    assert 'unrelated' in json.loads(events.read_bytes()) and 'unrelated' not in json.loads((pack/'assets/mcmod/sounds.json').read_bytes())
    print('PASS backup, project and preview pack, other sounds preserved')
    with patch.object(ui.W.QInputDialog,'getItem',return_value=(snapshot.name,True)):
        w.history()
    assert w.dirty and w.score.cues==orig.cues and a.Score(project).cues==after.cues
    w.save.click()
    assert a.Score(project).cues==orig.cues and a.Score(pack/'assets/mcmod').cues==orig.cues
    assert w.close()
    print('PASS restore to preview, apply and reopen')
    try:
        after.commit(backup,pack)
    except ValueError:
        pass
    else:
        raise AssertionError('stale editor overwrote changes')
    other=root/'other'
    other.mkdir()
    clean=a.Score(project)
    clean.cues[2].gain=10
    try:
        clean.commit(backup,other)
    except ValueError:
        pass
    else:
        raise AssertionError('foreign pack overwritten')
    write=a.atomic
    def blocked(path, data):
        if path==pack/'assets/mcmod/sounds.json':
            raise PermissionError('locked file')
        write(path,data)
    with patch.object(a,'atomic',blocked):
        try:
            clean.commit(backup,pack)
        except PermissionError:
            pass
        else:
            raise AssertionError('expected file to be locked')
    assert a.Score(project).cues==orig.cues and a.Score(pack/'assets/mcmod').cues==orig.cues
    print('PASS stale editor and foreign pack refused, locked-file rollback')


if __name__=='__main__':
    with tempfile.TemporaryDirectory() as tmp, patch.object(ui.W.QMessageBox,'warning',fail):
        verify(Path(tmp))
