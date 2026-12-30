import ipaddress,socket
from urllib.parse import urlsplit,parse_qs,urljoin
import re

def allowed(host,address):
    ip=ipaddress.ip_address(address.split('%')[0])
    if getattr(ip,'ipv4_mapped',None):ip=ip.ipv4_mapped
    if ip.is_global and not ip.is_multicast and not ip.is_reserved:return True
    return bool(ip in ipaddress.ip_network('198.18.0.0/15') and isinstance(host,str) and re.search('[a-zA-Z]',host))

def install():
    original=socket.getaddrinfo
    def public_addresses(host,*args,**kwargs):
        records=original(host,*args,**kwargs)
        if host is None:return records
        name=host.decode('ascii','ignore') if isinstance(host,bytes) else host
        addresses=[r for r in records if allowed(name,r[4][0])]
        if not addresses:raise socket.gaierror(socket.EAI_NONAME,'No public address')
        return addresses
    socket.getaddrinfo=public_addresses

def normalize(url,site,public,get):
    p=urlsplit(url)
    if site in ('youtube.com','youtu.be','youtube-nocookie.com'):
        from preview import youtube_id
        ident=youtube_id(url)
        if ident:return 'https://www.youtube.com/watch?v='+ident
    if site not in ('facebook.com','fb.watch','fb.com'):return url
    for _ in range(5):
        p=urlsplit(url)
        if not any(p.hostname==s or (p.hostname or '').endswith('.'+s) for s in ('facebook.com','fb.watch','fb.com')):
            raise ValueError('分享链接未指向 Facebook 作品。')
        if p.path.startswith(('/login','/checkpoint')):
            raise ValueError('Facebook 要求登录，请确认作品可以公开查看。')
        if p.hostname in ('fb.watch','fb.com','www.fb.watch','www.fb.com') or p.path.startswith('/share/'):
            public(url)
            with get(url,timeout=12,allow_redirects=False,stream=True) as r:
                if r.is_redirect:
                    url=urljoin(url,r.headers['Location'])
                    public(url)
                    continue
                r.raise_for_status()
        ident=parse_qs(p.query).get('v',[''])[0]
        if p.path.rstrip('/') in ('/watch','/video.php','/video/video.php') and re.fullmatch('[0-9]+',ident):
            return 'https://www.facebook.com/watch/?v='+ident
        if re.fullmatch(r'/(reel|[^/]+/videos)/[0-9]+/?',p.path):
            return 'https://www.facebook.com'+p.path
        return url
    raise ValueError('Facebook 分享地址跳转过多，请复制原帖链接。')

def xhs_media(text):
    urls=list(dict.fromkeys(text.split()))
    if not urls or not (urlsplit(urls[0]).hostname or '').endswith('.xhscdn.com'):return
    if len(urls)==1 and urlsplit(urls[0]).scheme=='http':return
    if len(urls)>40:raise ValueError('每批最多支持 40 个媒体链接')
    for u in urls:
        p=urlsplit(u)
        if p.scheme!='https' or not (p.hostname or '').endswith('.xhscdn.com') or p.username is not None or p.port not in (None,443):
            raise ValueError('请使用小红书 HTTPS 媒体直链')
    return urls

