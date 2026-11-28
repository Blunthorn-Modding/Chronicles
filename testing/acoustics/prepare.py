"""Prepare version-verified compile-only copies for the isolated Loom fixture."""
import hashlib,json,urllib.request,zipfile
from pathlib import Path
WORK=Path(__file__).resolve().parents[3]
CACHE=WORK/'cache/sound-physics-test'
CACHE.mkdir(parents=True,exist_ok=True)
(CACHE/'tmp').mkdir(exist_ok=True)
HERE=Path(__file__).resolve().parent
(HERE/'gradle.properties').write_text('org.gradle.jvmargs=-Xmx2G -Djava.io.tmpdir=\"'+str(CACHE/'tmp').replace('\\','/')+'\"\norg.gradle.parallel=false\n')
SPR=CACHE/'sound-physics-remastered-fabric-1.21.10-1.5.1.jar'
EXPECTED='7d360daf63de4faa0a98faff246bf4de1d450c7aaceb3db06811aac90ed95809225d4a673d881d6a094fbf0dd9e0b8172d42739b7464312cd09aa3468292bcb7'
if not SPR.exists():
    urllib.request.urlretrieve('https://cdn.modrinth.com/data/qyVF9oeo/versions/pDo1ElL2/'+SPR.name,SPR)
assert hashlib.sha512(SPR.read_bytes()).hexdigest()==EXPECTED,'Official SPR hash mismatch'
SVC=WORK/'server/mods/voicechat-fabric-1.21.10-2.6.22.jar'
LOCK=json.loads((WORK/'Chronicles-last-council/bootstrap.lock.json').read_text())
entry=next(m for m in LOCK['mods'] if m['slug']=='simple-voice-chat')
assert hashlib.sha512(SVC.read_bytes()).hexdigest()==entry['sha512'],'Installed SVC hash mismatch'
receipts=[]
for source in [SPR,SVC]:
    target=CACHE/('remap-input-'+source.name)
    with zipfile.ZipFile(source) as src,zipfile.ZipFile(target,'w') as dst:
        for item in src.infolist():
            data=src.read(item.filename)
            if item.filename=='META-INF/MANIFEST.MF':
                # Ignore build-tool minimum metadata in a compile-only development copy.
                # Original runtime artifacts are never edited. Every class/resource stays exact.
                data=('\r\n'.join(line for line in data.decode().splitlines() if line and not line.startswith('Fabric-Loom-Version:'))+'\r\n\r\n').encode()
            dst.writestr(item,data)
    with zipfile.ZipFile(source) as src,zipfile.ZipFile(target) as dst:
        changed=[n for n in src.namelist() if src.read(n)!=dst.read(n)]
        assert changed==['META-INF/MANIFEST.MF']
    receipts.append(dict(source=source.name,sha512=hashlib.sha512(source.read_bytes()).hexdigest(),compile_only_differences=changed))
(CACHE/'compile-input-verification.json').write_text(json.dumps(receipts,indent=2))
print('Verified official artifacts and compile-only manifest normalization')
