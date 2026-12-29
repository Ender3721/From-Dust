"""Entry point for the standalone Meridian piano roll."""
import sys
from pathlib import Path
from music_env import configure
configure()
from PyQt5 import QtCore as C, QtWidgets as W

def main():
    W.QApplication.setAttribute(C.Qt.AA_EnableHighDpiScaling,True)
    app=W.QApplication(sys.argv)
    app.setStyle('Fusion')
    smoke='--smoke' in sys.argv[1:]
    try:
        from musicdesk.desk import Studio
        studio=Studio()
    except Exception as exc:
        if smoke:raise
        W.QMessageBox.critical(None,'无法打开星钟乐谱',str(exc))
        return 1
    available=app.primaryScreen().availableGeometry()
    studio.resize(min(studio.width(),available.width()-20),min(studio.height(),available.height()-64))
    if smoke:studio.setAttribute(C.Qt.WA_DontShowOnScreen)
    studio.show()
    if smoke:
        app.processEvents()
        for i in range(3):
            studio.switch(i)
            studio.go_time(0)
            studio.grab()
            assert studio.song.tracks
        print('PASS standalone studio launch, all three documents and piano-roll drawing')
        return 0
    return app.exec_()

if __name__=='__main__':
    sys.exit(main())
