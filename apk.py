import zipfile,io,shutil,hashlib,posixpath
from pathlib import Path
assert hashlib.sha1(Path('../fast.aar').read_bytes()).hexdigest()=='9db4b55f3aa38a284218a8e39bfdc5949f8187e4'
lib=zipfile.ZipFile('../fast.aar')
prefix='jni/arm64-v8a/'
py=zipfile.ZipFile(io.BytesIO(lib.read(prefix+'libpython.zip.so')))
r=Path('../../runtime')
with zipfile.ZipFile('android.zip','w',8,compresslevel=3) as z:
 for f in py.infolist():
    if f.is_dir():continue
    item=f
    while item.external_attr>>28==10:
        item=py.getinfo(posixpath.normpath(posixpath.join(posixpath.dirname(item.filename),py.read(item).decode())))
    z.writestr(f.filename,py.read(item))
 for mod in 'yt_dlp yt_dlp_ejs requests idna urllib3 charset_normalizer certifi gallery_dl'.split():
    for p in (r/mod).rglob('*'):
        if p.is_file() and p.suffix not in ('.pyd','.pyc'):z.write(p,p.relative_to(r))
 z.write('save.py')
 z.write('preview.py')
 z.write('bili.py')
 z.write('douyin.py')
 z.write('resolver.py')
 z.write('media_net.py')
 z.write('sitecustomize.py')
shutil.copyfile('base.apk','raw.apk')
with zipfile.ZipFile('raw.apk','a',8) as a:
 a.write('classes.dex')
 for n in ['libpython.so','libqjs.so']:a.writestr('lib/arm64-v8a/'+n,lib.read(prefix+n))
 a.write('android.zip','assets/engine.zip',0)
with zipfile.ZipFile('android.zip') as z:
 assert z.read('usr/lib/libpython3.12.so').startswith(b'\x7fELF')
 assert z.testzip() is None
 assert all(n in z.namelist() for n in ['requests/__init__.py','gallery_dl/__main__.py','yt_dlp/__main__.py','save.py','usr/etc/tls/cert.pem'])
