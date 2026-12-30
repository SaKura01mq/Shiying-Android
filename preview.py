from html.parser import HTMLParser
from urllib.parse import urljoin,urlsplit,parse_qs
import re
import json

class Preview(HTMLParser):
    def __init__(self):
        super().__init__()
        self.tags={}
        self.in_video=False
        self.ld=False
    def handle_endtag(self,tag):
        if tag=='video':self.in_video=False
        if tag=='script':self.ld=False
    def handle_data(self,text):
        if not self.ld:return
        try:data=json.loads(text)
        except (ValueError,RecursionError):return
        stack=[data]
        while stack:
            item=stack.pop()
            if isinstance(item,list):stack.extend(reversed(item))
            if not isinstance(item,dict):continue
            kind=item.get('@type')
            link=item.get('contentUrl')
            if kind in ('VideoObject','ImageObject') and isinstance(link,str):
                self.tags.setdefault('video' if kind=='VideoObject' else 'photo',[]).append(link)
            stack.extend(reversed(list(item.values())))
    def handle_starttag(self,tag,attrs):
        a=dict(attrs)
        if tag=='script':self.ld=a.get('type')=='application/ld+json'
        if tag=='video':
            self.in_video=True
            if a.get('poster'):self.tags.setdefault('poster',[]).append(a['poster'])
        if self.in_video and tag in ('video','source') and a.get('src'):
            self.tags.setdefault('video',[]).append(a['src'])
        if tag=='link' and a.get('rel')=='image_src' and a.get('href'):
            self.tags.setdefault('og:image',[]).append(a['href'])
        if tag!='meta':return
        key=(a.get('property') or a.get('name') or '').lower()
        if a.get('content'):self.tags.setdefault(key,[]).append(a['content'])

def youtube_id(u):
    p=urlsplit(u)
    if p.hostname in ('youtu.be','www.youtu.be'):ident=p.path.strip('/')
    elif p.hostname in ('www.youtube.com','youtube.com','m.youtube.com','music.youtube.com','youtube-nocookie.com','www.youtube-nocookie.com'):
        parts=p.path.strip('/').split('/')
        ident=parts[1] if len(parts)>1 and parts[0] in ('live','shorts','embed','v') else parse_qs(p.query).get('v',[''])[0]
    else:return
    if re.fullmatch('[A-Za-z0-9_-]{11}',ident):return ident

def check_page(url,status=200):
    path=urlsplit(url).path.strip('/').lower()
    host=urlsplit(url).hostname or ''
    if host=='xiaohongshu.com' or host.endswith('.xiaohongshu.com'):
        if path=='login' or status==401:
            raise ValueError('小红书返回登录页，未取得笔记媒体。')
        if path=='404' or status in (404,410):
            raise ValueError('小红书提示当前笔记暂时无法浏览，未取得图片或视频。')
        if not path:
            raise ValueError('小红书跳转到首页，未返回笔记内容。')
    if path.startswith('404/sec_') and host.endswith('.xiaohongshu.com'):
        raise ValueError('小红书返回受限页面，未取得笔记媒体。')
    if status in (404,410) or path.startswith('404/') or path in ('404','404.html','not-found','error/404'):
        raise ValueError('作品链接已失效或平台返回了 404 页面，请从原作品重新分享。')
    if status==401 or path in ('login','signin','accounts/login','passport/login'):
        raise ValueError('平台要求登录，未获取到公开作品。')

def preview(u,mode,d,public,direct,requests):
    ident=youtube_id(u)
    if mode=='cover' and ident:
        for size in ('maxresdefault','hqdefault'):
            try:
                if direct(f'https://i.ytimg.com/vi/{ident}/{size}.jpg',d,'封面','photo'):return
            except (requests.RequestException,ValueError):pass
    for _ in range(6):
        public(u)
        check_page(u)
        with requests.get(u,stream=True,allow_redirects=False,timeout=12) as r:
            if r.is_redirect:
                u=urljoin(u,r.headers['Location'])
                continue
            check_page(u,r.status_code)
            r.raise_for_status()
            if 'text/html' not in r.headers.get('Content-Type',''):return
            parser=Preview()
            data=bytearray()
            for block in r.iter_content(65536):
                data.extend(block)
                if len(data)>=1500000:break
            parser.feed(data.decode('utf8','replace'))
            parser.close()
            break
    else:return
    tags=parser.tags
    caption=tags.get('og:description') or tags.get('og:title')
    if caption:(d/'caption.txt').write_text(caption[0][:5000],'utf8')
    videos=['video','og:video:secure_url','og:video:url','og:video','twitter:player:stream']
    images=['photo','og:image:secure_url','og:image:url','og:image','twitter:image','poster']
    keys={'video':videos,'photo':images,'cover':['poster']+images,'auto':videos+['photo']}[mode]
    seen=set()
    for key in keys:
        count=0
        for link in tags.get(key,[]):
            address=urljoin(u,link)
            if address in seen:continue
            if urlsplit(address).hostname=='picasso-static.xiaohongshu.com':continue
            if re.search(r'(^|[/_.-])(logo|favicon|default[-_]avatar)([/_.-]|$)',urlsplit(address).path,re.I):continue
            if len(seen)>=48:return
            seen.add(address)
            try:
                if direct(address,d,'媒体-%02d'%count,'video' if key in videos else 'photo'):
                    count+=1
                    if mode not in ('photo','auto') or key in videos or count>=40:return
            except (ValueError,requests.RequestException,OSError):continue
        if count:return
