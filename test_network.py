import sys
sys.path.insert(0,'.')
from media_net import *
from unittest.mock import patch
for address in ['127.0.0.1','::1','10.1.1.1','192.168.3.3','169.254.169.254','::ffff:127.0.0.1','2001::1','224.1.1.1']:
 assert not allowed('test.example',address),address
assert not allowed('198.18.0.1','198.18.0.1')
with patch.object(socket,'getaddrinfo',return_value=[(0,0,0,0,('2001::1',443)),(0,0,0,0,('8.8.8.8',443))]):
 install()
 assert socket.getaddrinfo('example.com',443)==[(0,0,0,0,('8.8.8.8',443))]
def norm(u):return normalize(u,urlsplit(u).hostname,urlsplit,None)
for u in ('https://youtu.be/jNQXAC9IVRw?t=1','https://www.youtube.com/shorts/jNQXAC9IVRw?si=1','https://m.youtube.com/watch?v=jNQXAC9IVRw&list=a'):
 assert normalize(u,'youtube.com',urlsplit,None)=='https://www.youtube.com/watch?v=jNQXAC9IVRw'
class Redirect:
 is_redirect=True
 headers={'Location':'https://m.facebook.com/reel/12345/?ref=abc'}
 def __enter__(self):return self
 def __exit__(self,*args):pass
for u in ['https://fb.watch/test/','https://www.facebook.com/share/v/example/']:
 assert normalize(u,'facebook.com',urlsplit,lambda *a,**kw:Redirect())=='https://www.facebook.com/reel/12345/'
assert normalize('https://m.facebook.com/watch/?v=123&ref=a','facebook.com',urlsplit,None)=='https://www.facebook.com/watch/?v=123'
print('network and link tests OK')
a='https://sns-img-qc.xhscdn.com/test?abc=1&b=2'
assert xhs_media(a+' '+a+' '+a+'3')==[a,a+'3']
assert not xhs_media('https://xhslink.com/o/test')
for bad in ['https://xhscdn.com.invalid/','https://user@s.xhscdn.com/','http://s.xhscdn.com/']:
 try:xhs_media(a+' '+bad)
 except ValueError:continue
 raise AssertionError(bad)
print('XHS batch validation OK')
