"""Private, headless edit and playback checks for the chamber arrangements."""
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch
import shutil

from music_env import configure
configure()
import numpy as np
from PyQt5 import QtMultimedia as M, QtWidgets as W
from score_assets import ASSETS, DIR, NAMES, Score, decode
from piano_check import Device, NullPlayer
from musicdesk.desk import Studio, Qt
from musicdesk.song import ARRANGED, ARRANGED_MARKERS, Song, Track, read_midi, MAX_TRACKS
from musicdesk.mix import render, RATE, preview

def validate(root):
    for cue,seconds in zip(NAMES,(80,60,60)):
        s=Song.arranged(cue)
        assert not s.mix and s.edition=='chamber' and s.secs(s.length)==seconds
        m=read_midi(ARRANGED/(cue+'.mid'),cue)
        assert m.edition==s.edition and (m.bpm,m.length)==(s.bpm,s.length)
        assert Song.decode(s.encode()).encode()==s.encode()
        sketch=read_midi(ARRANGED/'themes'/(cue+'.mid'),'battle' if cue!='battle' else 'prepare')
        assert sketch.cue==cue and len(sketch.tracks)==1
        assert sketch.secs(sketch.length)==(30 if cue=='prepare' else 7.5)
        part=sketch.tracks[0].notes
        assert all(a.end<=b.start for a,b in zip(part,part[1:]))
        assert [n.pitch for n in part[:4]]=={
            'prepare':[55,54,62,57], 'battle':[86,89,93,95], 'finale':[74,77,81,83]
        }[cue]
        for j,t in zip(m.tracks,s.tracks,strict=True):
            assert (j.name,j.program,j.gain)==(t.name,t.program,t.gain)
            assert sorted(n.data()[:4] for n in j.notes)==sorted(n.data()[:4] for n in t.notes)
            x=preview(t.program,t.notes[0].pitch,80,s.edition)
            assert np.isfinite(x).all() and x.std()>.001
        full=render(s)
        assert full.shape==(seconds*RATE,2) and 0.04<full.std()<.16 and np.max(abs(full))<.96
        assert np.max(abs(full[[0,-1]]))<.0001
        assert np.min(full.reshape(seconds,-1).std(axis=1))>.009
        # Turning off a line must leave no embedded performance of that line.
        for t in s.tracks:t.mute=True
        assert not np.any(render(s))
        for t in s.tracks:t.mute=False
        if cue=='prepare':
            m=s.tracks[0]
            assert [(n.pitch,n.length) for n in m.notes if 320<=n.start<352]==[(55,5),(54,27)]
            assert any(n.start>=704 for n in s.tracks[4].notes)
            n=next(n for n in m.notes if n.start==325)
            n.pitch+=2
            diff=render(s)-full
            assert np.max(abs(diff[:23*RATE]))<.0002
            assert diff[26*RATE:27*RATE].std()>.016
            assert np.max(abs(diff[36*RATE:]))<.0002
        else:
            entries=sorted(set(round(s.secs(min(n.start for n in t.notes)),3) for t in s.tracks))
            assert len(entries)>=5 and entries[0]==0 and 30 in entries
            assert [n.pitch for n in s.tracks[0 if cue=='battle' else 1].notes[:4]]==[86,89,93,95]
            if cue=='finale':
                assert 86 in [n.pitch for n in s.tracks[0].notes if s.secs(n.start)<=14.2<s.secs(n.end)]
            print('PASS',cue,'entries',entries)
        print('PASS',cue,seconds,'s',len(s.tracks),'layers',sum(len(t.notes) for t in s.tracks),'notes, MIDI, levels, loop edges, mutes')
    # Channel ten remains reserved for percussion when exporting additional split tracks.
    s=Song.arranged('finale')
    while len(s.tracks)<MAX_TRACKS:
        i=len(s.tracks)
        s.tracks.append(Track(str(i),40+i))
        s.add(i,i*4,6,74,76)
    dest=root/'twelve.mid'
    dest.write_bytes(s.midi())
    restored=read_midi(dest,'finale')
    assert [t.program for t in restored.tracks]==[t.program for t in s.tracks]
    print('PASS 12 editable tracks with percussion and melody channel separation')

def interface(root):
    app=W.QApplication([])
    app.setStyle('Fusion')
    assets=root/'resources'
    work=root/'notes'
    backup=root/'backup'
    shutil.copytree(ASSETS/DIR,assets/DIR)
    shutil.copy2(ASSETS/'sounds.json',assets)
    initial=Score(assets)
    w=Studio(work,assets,backup)
    w.setAttribute(Qt.WA_DontShowOnScreen)
    w.show()
    app.processEvents()
    for i,cue in enumerate(NAMES):
        w.switch(i)
        assert w.sound_mode.currentText()=='重编版'
        source=w.song.encode()
        for j,(sec,label,lane) in enumerate(ARRANGED_MARKERS[i]):
            w.shortcuts[j].click()
            assert w.active==lane and label in w.shortcuts[j].text()
            assert abs(w.song.secs(w.pos)-sec)<.01
        w.shortcuts[1].click()
        assert w.roll.selection() and w.separate.isEnabled()
        w.separate.click()
        assert len(w.song.tracks)==[8,9,9][i]
        w.program_changed(w.instrument.findData(46))
        assert w.track.program==46
        w.undo()
        w.undo()
        assert w.song.encode()==source
        w.play.click()
        assert w.playing
        w.ab_btn.click()
        assert w.playing and w.ab_btn.isChecked()
        w.ab_btn.click()
        w.play.click()
        assert not w.playing and not w.ab_btn.isChecked()
        w.cut_bars(128,256)
        cut=w.song.encode()
        assert w.song.bar_count==28
        assert len(render(w.song))==round(RATE*w.song.secs(896))
        w.mode_changed(0)
        assert w.song.encode()==Song.original(cue).encode()
        w.mode_changed(2)
        assert w.song.encode()==cut
        w.undo()
        w.undo()
        w.undo()
        assert w.song.encode()==source
        w.store_file()
    assert Score(assets).initial==initial.initial
    w.switch(0)
    w.load_document(ARRANGED/'themes'/'finale.mid')
    assert w.cue=='finale' and w.song.bar_count==4 and len(w.song.tracks)==1
    w.undo()
    assert w.song.encode()==Song.arranged('finale').encode()
    print('PASS single-line themes open in their own tabs and undo restores the arrangement')
    w.switch(2)
    w.gain.setValue(83)
    changed=w.song.encode()
    snapshot=w.apply()
    assert Score(snapshot).initial==initial.initial
    after=Score(assets)
    assert after.cues[:2]==initial.cues[:2] and after.cues[2]!=initial.cues[2]
    x,sr=decode(after.cues[2].audio)
    assert sr==48000 and x.shape==(60*sr,2)
    assert w.close()
    w=Studio(work,assets,backup)
    assert w.documents['finale'].encode()==changed
    assert w.close()
    Song.original('prepare').write(work/'prepare.json')
    w=Studio(work,assets,backup)
    assert w.song.encode()==Song.original('prepare').encode()
    assert w.documents['battle'].edition=='chamber'
    w.mode_changed(2)
    assert w.song.encode()==Song.arranged('prepare').encode()
    w.undo()
    assert w.close()
    print('PASS editor defaults, navigation, split, undo, A/B playback, cuts, version switch, save, re-open and single-cue write to sandbox')

if __name__=='__main__':
    with TemporaryDirectory() as tmp, patch.object(M,'QAudioDeviceInfo',Device), \
            patch.object(M,'QAudioOutput',NullPlayer), \
            patch.object(W.QMessageBox,'warning',side_effect=AssertionError('unexpected warning')), \
            patch.object(W.QMessageBox,'question',return_value=W.QMessageBox.Cancel):
        validate(Path(tmp))
        interface(Path(tmp))
