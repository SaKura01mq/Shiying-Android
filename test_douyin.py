import sys

sys.path.insert(0,'.')
import douyin
from urllib.parse import urlsplit
ident='6982497745948921092'
for u,photo in [('www.douyin.com/video/'+ident,False),('www.iesdouyin.com/share/slides/'+ident+'/',True),('www.douyin.com/?modal_id='+ident,False)]:
 assert douyin.identify('https://'+u,urlsplit)==(ident,photo)
assert not douyin.extract('<title>test</title>',ident)
