import sys,tempfile
sys.path.insert(0,'.')
from resolver import *
from pathlib import Path
url='https://aweme.snssdk.com/aweme/v1/playwm/?video_id=example'
video={'play_addr':{'url_list':[url]}}
assert playback(video)==[url.replace('playwm','play'),url]
assert playback({'play_addr':{'url_list':['https://example.org/playwm/']}})==['https://example.org/playwm/']
info=douyin_media({'images':[{'url_list':['https://example.org/1.png'],'video':video}],'desc':'图片'})
assert info['photos']==[['https://example.org/1.png']] and info['live']==[playback(video)]
with tempfile.TemporaryDirectory() as t:
 hits=[]
 def get(u,d,n,*args):
  hits.append((u,n))
  return u==url
 assert cache(info,'live',Path(t),None,get)
 assert len(hits)==2 and hits[-1][1].startswith('分享版')
try:douyin_media({'status':{'is_private':True}})
except ValueError:pass
else:raise AssertionError()
x=page_media('https://www.xiaohongshu.com/explore/123','window.__INITIAL_STATE__={"note":{"noteDetailMap":{"123":{"note":{"imageList":[{"urlDefault":"https://example.org/1.jpg"}],"title":"测试"}}}}}')
assert x['photos']==[['https://example.org/1.jpg']]
k=page_media('https://www.kuaishou.com/short-video/abc','window.__APOLLO_STATE__={"defaultClient":{"one":{"id":"other","photoUrl":"bad"},"two":{"id":"abc","photoUrl":"https://example.org/a.mp4"}}}')
assert k['video']==['https://example.org/a.mp4']
print('resolver OK')
html='window.INIT_STATE = {"key":{"photo":{"mainMvUrls":[{"url":"https://example.org/m.mp4"}],"coverUrls":[{"url":"https://example.org/c.jpg"}]}}}'
k=page_media('https://m.gifshow.com/fw/photo/abc',html)
assert k['video']==['https://example.org/m.mp4'] and k['cover']==['https://example.org/c.jpg']
assert not ks_media('window.INIT_STATE = {"one":{"photo":{}},"two":{"photo":{}}}')
u='https://www.xiaohongshu.com/discovery/item/123'
stream={'h264':[{'masterUrl':'//example.org/v.mp4','backupUrls':['https://example.org/b.mp4']}]}
note={'id':'123','imageList':[{'url':'//example.org/1.jpg','stream':stream},{'infoList':[{'url':'https://example.org/2.jpg'}]}]}
def mobile():
 return page_media(u,'window.__INITIAL_SSR_STATE__='+json.dumps({'noteData':{'data':note}}))
assert mobile()['photos']==[['https://example.org/1.jpg'],['https://example.org/2.jpg']]
assert mobile()['live']==[['https://example.org/v.mp4','https://example.org/b.mp4']]
note.update(type='video')
assert not cache(mobile(),'auto',None,None,lambda *args:1/0)
note.update(video={'media':{'stream':stream}})
assert mobile()['video']==mobile()['live'][0]
note.update(id='other')
assert mobile() is None
for path in ('/','/login','/404','/404/sec_test'):
 try:check_page('https://www.xiaohongshu.com'+path)
 except ValueError as e:assert '小红书' in str(e)
 else:raise AssertionError(path)
print('XHS fixtures OK')

# A Douyin photo post can also advertise a generated video.
photo_url='https://example.org/photo.webp'
movie_url='https://example.org/clip.mp4'
mixed=douyin_media({'images':[{'url_list':[photo_url]}],'video':{'play_addr':{'url_list':[movie_url]}}})
with tempfile.TemporaryDirectory() as temp:
 for mode,expected in [('auto',photo_url),('photo',photo_url),('video',movie_url)]:
  requested=[]
  def fetch(address,*args):
   requested.append(address)
   return True
  assert cache(mixed,mode,Path(temp),None,fetch)
  assert requested==[expected]
print('Douyin photo priority OK')
