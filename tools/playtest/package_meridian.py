from pathlib import Path
from zipfile import ZipFile,ZIP_DEFLATED
import hashlib,re,sys
qa=Path(sys.argv[1]).resolve()
log=(qa/'check-meridian.log').read_text(encoding='utf-8',errors='replace')
assert 'DUST_CHECK PASS meridian' in log
world=(qa/'saves'/re.search(r'DUST_CHECK MERIDIAN_SAVED (check-meridian-\d+)',log)[1]).resolve()
assert world.parent==qa/'saves'
files=[f for f in sorted(world.rglob('*')) if f.is_file() and not (f.name.endswith(('.lock','.dat_old','.tmp','.bak')) or 'serverconfig' in f.parts)]
assert len(list((world/'playerdata').glob('*.dat')))==1
out=Path('demo/FromDust-Meridian.zip')
with ZipFile(out,'w',compression=ZIP_DEFLATED,compresslevel=6) as z:
 for f in files:z.write(f,'FromDust-Meridian/'+f.relative_to(world).as_posix())
with ZipFile(out) as z:
 assert z.testzip()==None and all(z.read('FromDust-Meridian/'+f.relative_to(world).as_posix())==f.read_bytes() for f in files)
print(out,len(files),out.stat().st_size,hashlib.sha256(out.read_bytes()).hexdigest())
