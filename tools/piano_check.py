"""Headless editor integration checks. Never use the real mod output or a real game directory."""
import os
import sys
import shutil
import tempfile
from pathlib import Path
from unittest.mock import patch

from music_env import configure
configure()
if os.name!='nt':
    os.environ.setdefault('QT_QPA_PLATFORM','offscreen')
from PyQt5 import QtCore as C,QtGui as G,QtWidgets as W,QtMultimedia as M
from PyQt5.QtTest import QTest
from score_assets import Score, ASSETS, DIR, PACK
from score_check import Device, SilentPlayer
from musicdesk.desk import Studio,Qt
from musicdesk.song import Song,NAMES,SCORES,read_midi
from musicdesk.mix import render,recording,encode,RATE
import numpy as np

class NullPlayer(SilentPlayer):
    def setBufferSize(self,n):
        assert n>0

def tests(root):
    app=W.QApplication([])
    app.setStyle('Fusion')
    assets=root/'project'
    backup=root/'backup'
    profile=root/'client'
    pack=profile/'resourcepacks'/PACK
    profile.mkdir()
    shutil.copytree(ASSETS/DIR,assets/DIR)
    shutil.copy2(ASSETS/'sounds.json',assets)
    reference=Score(assets)
    before_files=reference.initial
    for cue in NAMES:
        song=Song.original(cue)
        assert Song.decode(song.encode()).encode()==song.encode()
        assert np.array_equal(render(song),recording(cue))
        midi=read_midi(SCORES/(cue+'.mid'),cue)
        assert midi.bpm==song.bpm and midi.length==song.length
        for track,src in zip(midi.tracks,song.tracks,strict=True):
            assert track.program==src.program and track.name==src.name
            assert sorted(n.data()[:4] for n in track.notes)==sorted(n.data()[:4] for n in src.notes)
        signal=render(midi)
        assert np.isfinite(signal).all() and .025<signal.std()<.175
        assert abs(signal).max()<.98
        print('PASS',cue,'unedited audio exact, MIDI round-trip and instrument render',
              sum(len(t.notes) for t in song.tracks),'notes')
    # Verify a real pitch edit in the second theme, including unaffected parts of the master.
    song=Song.original('finale')
    note=next(n for n in song.tracks[0].notes if n.start==240)
    assert note.pitch==74
    note.pitch+=2
    changed=render(song)
    original=recording('finale')
    def amplitude(pcm,frequency):
        a=pcm[int(14.17*RATE):int(14.92*RATE)].mean(axis=1)
        fft=abs(np.fft.rfft(a*np.hanning(len(a)),n=RATE))
        return fft[frequency-9:frequency+10].max()
    assert amplitude(changed,587)<.2*amplitude(original,587)
    assert amplitude(changed,659)>4*amplitude(original,659)
    assert np.array_equal(changed[:13*RATE],original[:13*RATE])
    assert np.array_equal(changed[16*RATE:],original[16*RATE:])
    print('PASS original mix pitch edit at 14 s and unchanged audio outside edited region')
    # Cut the same timeline several times, including partial bars and crossing notes.
    s=Song.original('prepare')
    s.add(0,119,153,86,83)
    s.cut(128,256)
    assert s.tracks[0].notes[-1].data()[:2]==[119,25]
    remaining=list(range(0,128))+list(range(256,1024))
    for left,right in [(11,15),(86,176),(410,430),(0,16)]:
        del remaining[left:right]
        s.cut(left,right)
        assert [k for a,b in s.spans for k in range(a,b)]==remaining
        assert all(0<=n.start<n.end<=len(remaining) for t in s.tracks for n in t.notes)
        assert Song.decode(s.encode()).length==len(remaining)
    test_midi=root/'partial.mid'
    test_midi.write_bytes(s.midi())
    assert read_midi(test_midi,s.cue).length==len(remaining)
    print('PASS sequential and fractional cuts, crossing notes and exact MIDI duration')
    w=Studio(root/'work',assets,backup,initial='original')
    w.setAttribute(Qt.WA_DontShowOnScreen)
    w.show()
    app.processEvents()
    r=w.roll
    def send(kind,pos,button,buttons,mods):
        event=G.QMouseEvent(kind,C.QPointF(pos),button,buttons,mods)
        app.sendEvent(r,event)
    def drag(start,end=None,btn=Qt.LeftButton,mods=Qt.NoModifier):
        send(C.QEvent.MouseButtonPress,start,btn,btn,mods)
        if end is not None:
            send(C.QEvent.MouseMove,end,Qt.NoButton,btn,mods)
        send(C.QEvent.MouseButtonRelease,end if end is not None else start,btn,Qt.NoButton,mods)
        app.processEvents()
    def shortcut(key,mods=Qt.NoModifier):
        QTest.keyClick(r,key,mods)
        app.processEvents()
    def xy(t,k):
        return C.QPoint(r.x(t)+2,r.y(k)+r.rh//2)
    original_doc=w.song.encode()
    # The musician has already removed the lead notes, leaving four empty bars in this lane.
    w.track.notes[:]=[n for n in w.track.notes if not 128<=n.start<256]
    before_cut=w.song.encode()
    w.sync()
    r.zoom(.24)
    r.hbar.setValue(0)
    drag(C.QPoint(r.x(128),15),C.QPoint(r.x(256),15))
    assert w.ab==(128,256) and w.cut_btn.text()=='剪掉选段'
    w.cut_btn.click()
    assert w.song.length==896 and w.song.bar_count==28 and w.ab is None
    shortened=render(w.song)
    raw=recording('prepare')
    assert len(shortened)==70*RATE and w.song.tracks[1].notes[0].start==192
    assert np.array_equal(shortened[RATE:9*RATE],raw[RATE:9*RATE])
    assert np.array_equal(shortened[11*RATE:69*RATE],raw[21*RATE:79*RATE])
    assert '00:15' in w.shortcuts[0].text()
    w.undo()
    assert w.song.encode()==before_cut
    def confirm_bars():
        dlg=W.QApplication.activeModalWidget()
        begin,last=dlg.findChildren(W.QSpinBox)
        begin.setValue(5)
        last.setValue(8)
        next(b for b in dlg.findChildren(W.QPushButton) if b.text()=='剪掉并接上').click()
    C.QTimer.singleShot(60,confirm_bars)
    w.cut_btn.click()
    assert w.song.length==896 and w.song.spans==[[0,128],[256,1024]]
    w.undo()
    assert w.song.encode()==before_cut
    w.redo()
    assert w.song.length==896
    w.replace_state(original_doc)
    w.histories[w.cue]=([],[])
    w.rewind()
    r.zoom(6./r.scale)
    r.center_note()
    print('PASS range drag, numeric cut of bars 5 through 8, 80 to 70 seconds, rollback and redo')
    count=len(w.track.notes)
    p=xy(8,65)
    drag(p,xy(14,65))
    selected=r.selection()[0]
    assert selected.pitch==65 and selected.start==8 and selected.length==6
    assert len(w.track.notes)==count+1
    before=selected.data()
    drag(r.note_rect(selected).center(),r.note_rect(selected).center()+C.QPoint(round(r.scale*4),-r.rh*2))
    assert selected.pitch==67 and selected.start==12 and selected.length==6
    edge=C.QPoint(r.note_rect(selected).right()-1,r.note_rect(selected).center().y())
    drag(edge,edge+C.QPoint(int(r.scale*2),0))
    assert selected.length==8
    drag(C.QPoint(r.x(selected.start)+2,r.lane+19))
    assert selected.velocity>84
    w.adjust_vel.setValue(57)
    assert selected.velocity==57
    shortcut(Qt.Key_D,Qt.ControlModifier)
    assert len(w.track.notes)==count+2
    shortcut(Qt.Key_Up,Qt.ShiftModifier)
    assert r.selection()[0].pitch==79
    shortcut(Qt.Key_Delete)
    assert len(w.track.notes)==count+1
    w.undo()
    assert len(w.track.notes)==count+2
    w.redo()
    assert len(w.track.notes)==count+1
    selected=w.track.notes[-1]
    drag(r.note_rect(selected).center(),btn=Qt.RightButton)
    assert len(w.track.notes)==count
    print('PASS draw, drag, resize, velocity, duplicate, transpose octave, delete, undo and redo')
    drag(xy(0,69),xy(30,58),mods=Qt.ShiftModifier)
    assert len(r.selected)>=4
    shortcut(Qt.Key_C,Qt.ControlModifier)
    assert r.clipboard
    w.plus.click()
    assert len(w.song.tracks)==5 and w.active==4
    w.seek(32)
    shortcut(Qt.Key_V,Qt.ControlModifier)
    assert min(n.start for n in w.track.notes)==32 and r.selected
    w.program_changed(w.instrument.findData(73))
    w.gain.setValue(78)
    assert w.track.program==73 and w.track.gain==78
    w.lanes[4].mute.click()
    assert w.track.mute
    w.lanes[4].mute.click()
    w.lanes[4].solo.click()
    assert w.solo==4
    w.lanes[4].solo.click()
    assert w.solo==-1
    w.mode_changed(1)
    assert not w.song.mix
    w.bpm.setValue(106)
    w.mode_changed(0)
    assert w.song.bpm==96 and w.song.mix
    print('PASS box select, copy to new track, instrument, gain, solo, mute, tempo and mix')
    w.tabs[2].click()
    assert w.cue=='finale'
    w.shortcuts[0].click()
    assert abs(w.song.secs(w.pos)-14)<.01
    assert w.active==0 and r.selection()[0].pitch==74
    count=len(w.track.notes)
    w.separate.click()
    assert w.active==5 and len(w.track.notes)==1 and len(w.song.tracks[0].notes)==count-1
    w.program_changed(w.instrument.findData(9))
    assert w.song.tracks[0].program==40 and w.track.program==9
    w.undo()
    w.undo()
    assert w.song.encode()==Song.original('finale').encode()
    w.shortcuts[1].click()
    assert w.active==2
    w.shortcuts[2].click()
    assert abs(w.song.secs(w.pos)-50)<.01
    w.rewind()
    drag(C.QPoint(r.x(8),15),C.QPoint(r.x(32),15))
    assert w.ab==(8,32) and w.loop.isChecked()
    w.play.click()
    assert w.playing and w.audio.end==w.song.secs(32)
    first=w.audio.out
    w.audio.out.clock=120000
    w.audio.update_position()
    assert w.pos>8
    w.ab_btn.click()
    assert first.status==M.QAudio.StoppedState and w.ab_btn.isChecked()
    w.audio.data.seek(w.audio.data.size())
    w.audio.out.status=M.QAudio.IdleState
    w.audio.update_position()
    assert w.playing and w.pos==8
    w.play.click()
    assert not w.playing
    drag(C.QPoint(r.x(8),15),btn=Qt.RightButton)
    assert w.ab is None
    w.tabs[0].click()
    assert w.active==0 and len(w.song.tracks)==5
    w.shortcuts[0].click()
    assert w.active==1 and w.track.program==42
    w.rewind()
    print('PASS isolated note instrument change, undo and cello/guitar location markers')
    assert not w.audio.transport and not w.ab_btn.isChecked()
    print('PASS cue tabs, 14s/50s locations, A/B listening, range looping, pause and reset')
    w.save()
    project=w.project_file('prepare')
    assert project.read_bytes()==w.song.encode() and Score(assets).initial==before_files
    w.choose_track(0)
    w.program_changed(w.instrument.findData(12))
    changed=w.song.encode()
    w.save()
    assert len(list((project.parent/'history').glob('*.json')))==1
    assert w.song.encode()==changed
    assert w.close()
    w=Studio(root/'work',assets,backup)
    assert w.song.encode()==changed
    for ext in ('mid','ogg','wav','json'):
        dest=root/('test.'+ext)
        with patch.object(W.QFileDialog,'getSaveFileName',return_value=(str(dest),'')):
            w.export_file(ext)
        assert dest.is_file() and dest.stat().st_size>100
        if ext=='mid':
            assert read_midi(dest,'prepare').tracks[0].program==12
        elif ext=='json':
            assert dest.read_bytes()==changed
        else:
            from score_assets import decode
            x,sr=decode(dest.read_bytes())
            assert sr==RATE and len(x)==80*RATE and np.isfinite(x).all()
    assert Score(assets).initial==before_files
    print('PASS save, history, reopen and MIDI/JSON/WAV/Ogg exports independent of game')
    snapshot=w.apply(pack)
    after=Score(assets)
    assert Score(snapshot).initial==before_files
    assert after.cues[0].audio!=reference.cues[0].audio and after.cues[0].audio.startswith(b'OggS')
    assert after.cues[1:]==reference.cues[1:] and Score(pack/'assets/mcmod').cues==after.cues
    w.load_document(SCORES/'prepare.json')
    w.apply()
    assert Score(assets).cues[0].audio==(Path(__file__).parent/'musicdesk/recordings/prepare.ogg').read_bytes()
    w.load_document(root/'test.mid')
    assert not w.song.mix
    w.mode_changed(0)
    assert not w.song.mix
    w.load_document(root/'test.json')
    assert w.song.encode()==changed
    w.save()
    w.close()
    print('PASS apply exactly one cue, automatic backup, optional pack, restore master and reopen projects')

if __name__=='__main__':
    with tempfile.TemporaryDirectory() as tmp, patch.object(M,'QAudioDeviceInfo',Device), \
            patch.object(M,'QAudioOutput',NullPlayer), \
            patch.object(W.QMessageBox,'warning',side_effect=AssertionError('unexpected warning')), \
            patch.object(W.QMessageBox,'question',return_value=W.QMessageBox.Cancel):
        tests(Path(tmp))
