"""Keep wheels from different Python versions apart. Never install into the global environment."""
import sys
import subprocess
import sysconfig
from pathlib import Path

base=Path(__file__).resolve().parent/'.cache'
cache=base/('music-'+sys.implementation.cache_tag+'-'+sysconfig.get_platform())
# A workstation that already ran the first editor can reuse its local, matching wheels.
old=base/'music'
if not cache.exists() and (old/('_cffi_backend'+sysconfig.get_config_var('EXT_SUFFIX'))).is_file():
    cache=old

def configure():
    if str(cache) not in sys.path:
        sys.path.insert(0,str(cache))

def verify():
    configure()
    import mido,numpy,scipy.signal,soundfile
    from PyQt5 import QtMultimedia,QtWidgets

if __name__=='__main__':
    try:
        verify()
    except (ImportError,OSError):
        cmd=[sys.executable,'-m','pip','install','--only-binary=:all:','--target',str(cache),
             '--disable-pip-version-check','soundfile==0.14.0','mido==1.3.3','PyQt5>=5.15.10','numpy','scipy']
        subprocess.run(cmd,check=True)
        subprocess.run([sys.executable,'-B','-c','from music_env import verify; verify()'],
                       cwd=Path(__file__).parent,check=True)
