import sys,runpy,tempfile,socket,requests
from pathlib import Path
from unittest.mock import patch
sys.path.insert(0,'.')
urls=['https://sns-img-qc.xhscdn.com/'+x for x in ['one','two','three']]
hits=[]
def get(u,**kw):
 hits.append(u)
 if u==urls[1] and hits.count(u)==1:raise requests.Timeout()
 r=requests.Response()
 r.status_code=403 if u==urls[2] else 200
 r.headers['Content-Type']='image/heif'
 r._content=b'\x00\x00\x00\x18ftypheic'
 r._content_consumed=True
 return r
with tempfile.TemporaryDirectory() as d,patch.object(socket,'getaddrinfo',return_value=[(0,0,0,0,('8.8.8.8',443))]),patch.object(requests,'get',get):
 sys.argv=['save.py',' '.join(urls),'auto',d]
 try:runpy.run_path('save.py')
 except SystemExit as e:assert e.code==0
 assert hits==[urls[0],urls[1],urls[1],urls[2]]
 assert len(list(Path(d).glob('*.heic')))==2
 assert '2/3' in (Path(d)/'caption.txt').read_text('utf8')
print('retry OK')
