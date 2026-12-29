"""Audio assets for the three Meridian cues. Only the Ogg files and sounds.json ship."""
import io
import json
import os
import sys
import tempfile
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
from music_env import configure
configure()
import numpy as np
import soundfile as sf

NAMES = ('prepare', 'battle', 'finale')
DIR = Path('sounds/music/meridian')
KEY = 'music.meridian.'
ASSETS = ROOT / 'src/main/resources/assets/mcmod'
PACK = 'FromDust-Music'
META = {'pack': {'pack_format': 34, 'description': '寸土工坊  ·  终焉星钟配乐调试'}}


def installed_pack():
    version = next(s.split('=', 1)[1] for s in (ROOT / 'gradle.properties').read_text('utf8').splitlines()
                   if s.startswith('mod_version='))
    settings = ROOT / 'local.properties'
    versions = Path(os.getenv('APPDATA') or Path.home()) / '.minecraft' / 'versions'
    if settings.is_file():
        for line in settings.read_text('utf-8-sig').splitlines():
            if line.startswith('pclVersionsRoot=') and line.partition('=')[2].strip():
                versions = Path(line.partition('=')[2].strip())
    profile = Path(os.getenv('MC_MOD_PROFILE') or versions / f'1.21.1-寸土工坊-{version}')
    return profile / 'resourcepacks' / PACK


def decode(blob):
    with sf.SoundFile(io.BytesIO(blob)) as reader:
        if reader.channels not in (1, 2) or not 0 < reader.frames <= reader.samplerate * 900:
            raise ValueError('请用不超过 15 分钟的单声道或立体声音频')
        if not 8000 <= reader.samplerate <= 192000:
            raise ValueError('采样率超出支持范围')
        audio = reader.read(dtype='float32', always_2d=True)
        if not np.isfinite(audio).all() or len(audio) < reader.samplerate // 4:
            raise ValueError('音频过短或文件损坏')
        return audio, reader.samplerate


def convert(path):
    source = path.read_bytes()
    data, rate = decode(source)
    if source.startswith(b'OggS') and rate in (44100, 48000) and sf.info(io.BytesIO(source)).subtype == 'VORBIS':
        return source
    if rate not in (44100, 48000):
        # libsndfile decodes at the original sample rate. Match common game output rates.
        from scipy.signal import resample_poly
        data = resample_poly(data, 48000, rate, axis=0)
        rate = 48000
    stream = io.BytesIO()
    # Keep the native Vorbis encoder's temporary buffer small on Windows.
    with sf.SoundFile(stream, 'w', samplerate=rate, channels=data.shape[1], format='OGG',
                      subtype='VORBIS', compression_level=0.45) as target:
        for start in range(0, len(data), 8192):
            target.write(data[start:start+8192])
    blob = stream.getvalue()
    decode(blob)
    return blob


def atomic(path, data):
    path.parent.mkdir(exist_ok=True, parents=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as f:
        f.write(data)
    try:
        os.replace(f.name, path)
    finally:
        Path(f.name).unlink(missing_ok=True)


@dataclass
class Cue:
    name: str
    gain: int
    audio: bytes
    original: str = ''

    @property
    def filename(self):
        return DIR / (self.name + '.ogg')


class Score:
    def __init__(self, path=ASSETS):
        self.path = path
        self.reload()

    def reload(self):
        events = json.loads((self.path / 'sounds.json').read_text('utf8'))
        self.cues = [
            Cue(k, round(events[KEY + k]['sounds'][0]['volume'] * 100), (self.path / DIR / (k + '.ogg')).read_bytes())
            for k in NAMES
        ]
        if any(not 1 <= cue.gain <= 100 for cue in self.cues):
            raise ValueError('曲目音量必须在 1% 到 100% 之间')
        self.initial = self.files()
        self.initial[Path('sounds.json')] = (self.path / 'sounds.json').read_bytes()

    def files(self):
        events = {KEY + c.name: {'replace': True, 'sounds': [{
            'name': 'mcmod:music/meridian/' + c.name, 'stream': True, 'volume': c.gain / 100
        }]} for c in self.cues}
        files = {c.filename: c.audio for c in self.cues}
        files[Path('sounds.json')] = (json.dumps(events, indent=2) + '\n').encode()
        return files

    def restore(self, snapshot):
        other = Score(snapshot)
        for cue in other.cues:
            decode(cue.audio)
        self.cues = other.cues

    def commit(self, backup_root, pack=None):
        files = self.files()
        event_file = Path('sounds.json')
        if any((self.path / rel).read_bytes() != blob for rel, blob in self.initial.items()):
            raise ValueError('工程文件已在其他地方修改。请重新载入后再保存。')
        # Preserve unrelated events in the mod. Only the three edited tracks go into the preview pack.
        source = files.copy()
        old = json.loads(self.initial[event_file])
        old.update(json.loads(files[event_file]))
        source[event_file] = (json.dumps(old, ensure_ascii=False, indent=2) + '\n').encode()
        if pack is not None:
            meta = pack / 'pack.mcmeta'
            if pack.exists() and (not meta.exists() or json.loads(meta.read_bytes()) != META):
                raise ValueError('目标目录有其他资源包，已取消写入')
        backup = backup_root / datetime.now().strftime('%Y%m%d-%H%M%S-%f')
        for rel, data in self.initial.items():
            atomic(backup / rel, data)
        pending = {self.path / rel: data for rel, data in source.items() if self.initial[rel] != data}
        if pack is not None:
            pending[pack / 'pack.mcmeta'] = json.dumps(META, ensure_ascii=False, indent=2).encode('utf8')
            pending.update({pack / 'assets/mcmod' / rel: data for rel, data in files.items()})
        previous = {}
        try:
            for path, data in pending.items():
                old_bytes = path.read_bytes() if path.is_file() else None
                if old_bytes == data:
                    continue
                atomic(path, data)
                previous[path] = old_bytes
        except OSError:
            for path, data in reversed(previous.items()):
                if data is None:
                    path.unlink(missing_ok=True)
                else:
                    atomic(path, data)
            raise
        self.reload()
        return backup
