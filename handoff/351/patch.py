import csv,hashlib,sys,os,tempfile,shutil
from pathlib import Path
base=Path(__file__).resolve().parent
if len(sys.argv)!=3: sys.exit('Use DRY-RUN, APPLY or ROLLBACK with a fresh 0.3.9 source folder.')
mode=sys.argv[1].lower()
root=Path(sys.argv[2]).resolve(strict=True)
backup=root.with_name(root.name+'.before-phase351')
if mode not in ('dry-run','apply','rollback'):sys.exit('Unknown action')
if (root/"version.txt").read_text().strip()!="0.3.9":sys.exit("Requires 0.3.9")
pin=root/'engine/FORGE_COMMIT'
if pin.read_text().strip()!='59f88f8f8e79f15e79fb993e5833ef74e2a562d0':sys.exit('Wrong Forge revision')
def check(f,h):
 if f.is_symlink() or (h=='-' and f.exists()) or (h!='-' and (not f.is_file() or hashlib.sha256(f.read_bytes().replace(b'\r\n',b'\n')).hexdigest()!=h)):sys.exit('Unexpected file state: '+str(f))
def write(f,data):
 if data is None:f.unlink();return
 f.parent.mkdir(parents=True,exist_ok=True)
 with tempfile.NamedTemporaryFile(dir=f.parent,delete=False) as t:t.write(data)
 os.replace(t.name,f)
undo=mode=='rollback'
ops=[]
for row in csv.DictReader((base/'manifest.csv').open()):
 p=row['path'];a=row['before'];b=row['after']
 for folder in (root,base/'files',backup):
  if (folder/p).resolve()!=folder/p:sys.exit('Unsafe path '+p)
 dest=root/p
 check(base/'files'/p,b);check(dest,b if undo else a)
 if undo:check(backup/p,a)
 ops.append((dest,backup/p,(backup if undo else base/'files')/p,a if undo else b,dest.read_bytes() if dest.exists() else None))
print(len(ops),'files verified')
if mode=='dry-run':sys.exit(0)
if not undo:
 backup.mkdir()
 for dest,bak,src,h,old in ops:
  if old is not None:write(bak,old)
done=[]
try:
 for dest,bak,src,h,old in ops:
  write(dest,None if h=='-' else src.read_bytes());done.append((dest,old));check(dest,h)
except BaseException:
 for dest,old in reversed(done):write(dest,old)
 raise
print(mode,'complete. Backup:',backup)
