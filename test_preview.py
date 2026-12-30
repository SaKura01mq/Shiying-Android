from preview import Preview
from pathlib import Path
import zipfile
p=Preview()
p.feed('''<video poster="cover.jpg"><source src="first.mp4"></video><audio><source src="bad.mp3"></audio>
<script type="application/ld+json">{"@graph":[{"@type":"VideoObject","contentUrl":"movie.mp4"},{"@type":"ImageObject","contentUrl":"a.png"},{"@type":"ImageObject","contentUrl":"b.png"}]}</script>''')
assert p.tags=={'poster':['cover.jpg'],'video':['first.mp4','movie.mp4'],'photo':['a.png','b.png']}
if Path('拾影.apk').exists():
 z=zipfile.ZipFile('拾影.apk')
 dex=z.read('classes.dex')
 assert all(s in dex for s in [b'ScaleGestureDetector',b'Main$Photo;',b'VideoView',b'ImageDecoder',b'SeekBar',b'Main$1;',b'Main$2;',b'engine217'])
 assert b'WebView' not in dex
print('OK')

from preview import youtube_id
assert youtube_id('https://youtu.be/aqz-KE-bpKQ?t=42')=='aqz-KE-bpKQ'
assert youtube_id('https://www.youtube.com/shorts/aqz-KE-bpKQ')=='aqz-KE-bpKQ'
assert not youtube_id('https://example.org/watch?v=aqz-KE-bpKQ')
from preview import check_page
for path,status in [('/404?source=note',200),('/not-found/',200),('/explore/123',410),('/login/',200),('/accounts/login/?next=abc',200)]:
 try:check_page('https://example.com'+path,status)
 except ValueError:continue
 raise AssertionError(path)
check_page('https://example.com/video/404')
print('page checks OK')

try:check_page('https://www.xiaohongshu.com/404/sec_abc')
except ValueError as exc:assert '小红书' in str(exc)
else:raise AssertionError()

