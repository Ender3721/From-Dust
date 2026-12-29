"""Bind the four demo worlds to a local profile for a new staged PCL install.
Only touches fresh copies of the packaged examples. Reads UUID from stdin."""
from pathlib import Path,PurePosixPath
import zipfile,gzip,uuid,zlib,sys,hashlib
dest=Path(sys.argv[1]).resolve()
props=dict(row.split('=',1) for row in Path('gradle.properties').read_text(encoding='utf8').splitlines() if '=' in row)
version=props['mod_version']
assert dest.name==f"{props['minecraft_version']}-寸土工坊-{version}"
assert dest.parent.name=='FromDust-v'+version.removeprefix('0.').replace('.','')+'-staging'
playerId=uuid.UUID(sys.stdin.readline().strip())
def ownerTag(tag,unique):
    return b'\x0b'+len(tag).to_bytes(2,'big')+tag+b'\x00\x00\x00\x04'+unique.bytes
def convert(folder,ownerCount,sha):
    archive=Path('demo')/(folder+'.zip')
    assert hashlib.sha256(archive.read_bytes()).hexdigest()==sha
    world=dest/'saves'/folder
    assert not world.exists()
    owners=playerTags=0
    out={}
    with zipfile.ZipFile(archive) as z:
        players=[PurePosixPath(t).stem for t in z.namelist() if '/playerdata/' in t]
        assert len(players)==1
        demoId=uuid.UUID(players[0])
        for s in z.namelist():
            if s.endswith('/'):continue
            original=z.read(s)
            rel=PurePosixPath(s.replace(str(demoId),str(playerId))).relative_to(folder)
            assert '..' not in rel.parts and not rel.is_absolute() and rel not in out
            data=original
            if s.endswith('/level.dat') or '/playerdata/' in s:
                b=gzip.decompress(original)
                old=ownerTag(b'UUID',demoId)
                assert b.count(old)==1 and b.count(demoId.bytes)==1
                data=gzip.compress(b.replace(old,ownerTag(b'UUID',playerId)),mtime=0)
                assert gzip.decompress(data).replace(playerId.bytes,demoId.bytes)==b
                playerTags+=1
            elif s.endswith('/mcmod_domain.dat'):
                b=gzip.decompress(original)
                old=ownerTag(b'owner',demoId)
                assert b.count(old)==1 and b.count(demoId.bytes)==1
                data=gzip.compress(b.replace(old,ownerTag(b'owner',playerId)),mtime=0)
                assert gzip.decompress(data).replace(playerId.bytes,demoId.bytes)==b
                playerTags+=1
            elif s.endswith('.mca'):
                r=bytearray(original)
                for i in range(1024):
                    p=int.from_bytes(r[i*4:i*4+3],'big')*4096
                    if not p:continue
                    length=int.from_bytes(r[p:p+4],'big')
                    assert r[p+4]==2
                    block=zlib.decompress(r[p+5:p+4+length])
                    if demoId.bytes not in block:continue
                    old=ownerTag(b'owner',demoId)
                    n=block.count(old)
                    assert n==block.count(demoId.bytes) and '/region/' in s
                    changed=block.replace(old,ownerTag(b'owner',playerId))
                    compressed=zlib.compress(changed,9)
                    new=(len(compressed)+1).to_bytes(4,'big')+b'\x02'+compressed
                    size=r[i*4+3]*4096
                    if len(new)>size:
                        assert len(r)%4096==0
                        p=len(r)
                        size=((len(new)+4095)//4096)*4096
                        r[i*4:i*4+3]=(p//4096).to_bytes(3,'big')
                        r[i*4+3]=size//4096
                    r[p:p+size]=new.ljust(size,b'\0')
                    assert zlib.decompress(r[p+5:p+len(new)]).replace(playerId.bytes,demoId.bytes)==block
                    owners+=n
                data=bytes(r)
            out[rel]=data
    expected=(3,31) if folder=='FromDust-Meridian' else (2,24)
    assert owners==ownerCount and (playerTags,len(out))==expected
    world.mkdir(parents=True,exist_ok=False)
    for rel,b in sorted(out.items(),key=lambda x:x[0].name=='level.dat'):
        f=world/rel
        f.parent.mkdir(parents=True,exist_ok=True)
        with open(f,'xb') as fp:fp.write(b)
        assert f.read_bytes()==b
    for folderName,ext in [('playerdata','.dat'),('advancements','.json'),('stats','.json')]:
        assert (world/folderName/(str(playerId)+ext)).is_file()
    print('Verified',folder,len(out),'files,',owners,'mill owners and',playerTags,'player tags')
convert('FromDust-Start',0,'3e308df9de95e4cdbaf16c5eb468d4f4ceafb239fd722f888e4ed7efbe6bd685')
convert('FromDust-Outpost',8,'f887d38c1616c3fbd4ed57a03e35912b741b5730a9df3caa9c7385dd7b17a5fa')
convert('FromDust-Armory',8,'1159daa52348a87fb5e62320ef5611714a31517bf4e25fa0c3fa0ca7b9f931fa')
convert('FromDust-Meridian',33,'8e9350e96300f4c8e2f8236caaeb995b5e278739b9eb265b4440a1359d07da1f')
